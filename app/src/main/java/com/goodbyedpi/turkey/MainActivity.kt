package com.goodbyedpi.turkey

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.goodbyedpi.turkey.model.TurkeyPresets
import com.goodbyedpi.turkey.vpn.ConnectionState
import com.goodbyedpi.turkey.vpn.GoodbyeDpiVpnService
import com.goodbyedpi.turkey.vpn.VpnState
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputLayout

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("goodbyedpi_turkey_prefs", MODE_PRIVATE) }

    private lateinit var tvStatusTitle: TextView
    private lateinit var tvStatusSubtitle: TextView
    private lateinit var btnToggle: MaterialButton
    private lateinit var radioGroupPresets: RadioGroup
    private lateinit var layoutCustomArgs: TextInputLayout
    private lateinit var etCustomArgs: EditText
    private lateinit var spinnerDns: Spinner
    private lateinit var tvLogs: TextView

    private var selectedPresetId: String = "default"
    private var selectedDnsAddress: String = TurkeyPresets.SYSTEM_DNS

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            launchVpnService()
        } else {
            VpnState.log("VPN izni reddedildi.")
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val stateListener: () -> Unit = {
        runOnUiThread { renderState() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatusTitle = findViewById(R.id.tvStatusTitle)
        tvStatusSubtitle = findViewById(R.id.tvStatusSubtitle)
        btnToggle = findViewById(R.id.btnToggle)
        radioGroupPresets = findViewById(R.id.radioGroupPresets)
        layoutCustomArgs = findViewById(R.id.layoutCustomArgs)
        etCustomArgs = findViewById(R.id.etCustomArgs)
        spinnerDns = findViewById(R.id.spinnerDns)
        tvLogs = findViewById(R.id.tvLogs)

        selectedPresetId = prefs.getString("preset_id", "default") ?: "default"
        val savedDnsAddress = prefs.getString("dns_addr", TurkeyPresets.SYSTEM_DNS)
        selectedDnsAddress = TurkeyPresets.dnsOptions.firstOrNull { it.address == savedDnsAddress }?.address
            ?: TurkeyPresets.SYSTEM_DNS
        etCustomArgs.setText(
            prefs.getString("custom_args", "--split 1+s --disorder 3+s --tlsrec 3+s --mod-http hcsmix,dcsmix")
        )

        setupPresets()
        setupDnsSpinner()
        requestNotificationPermissionIfNeeded()

        btnToggle.setOnClickListener {
            if (VpnState.state == ConnectionState.CONNECTED || VpnState.state == ConnectionState.CONNECTING) {
                stopVpnService()
            } else {
                savePreferences()
                prepareAndStartVpn()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        VpnState.addListener(stateListener)
        renderState()
    }

    override fun onStop() {
        VpnState.removeListener(stateListener)
        super.onStop()
    }

    private fun setupPresets() {
        radioGroupPresets.removeAllViews()
        TurkeyPresets.presets.forEachIndexed { index, preset ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                tag = preset.id
                text = "${preset.title}\n${preset.subtitle}"
                textSize = 14f
                setPadding(12, 18, 12, 18)
            }
            radioGroupPresets.addView(rb)
            if (preset.id == selectedPresetId || (index == 0 && selectedPresetId.isBlank())) {
                rb.isChecked = true
            }
        }

        updateCustomArgsVisibility()

        radioGroupPresets.setOnCheckedChangeListener { group, checkedId ->
            val rb = group.findViewById<RadioButton>(checkedId)
            val id = rb?.tag as? String ?: "default"
            selectedPresetId = id
            updateCustomArgsVisibility()
            savePreferences()
        }
    }

    private fun setupDnsSpinner() {
        val labels = TurkeyPresets.dnsOptions.map { it.label }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spinnerDns.adapter = adapter

        val currentIndex = TurkeyPresets.dnsOptions.indexOfFirst { it.address == selectedDnsAddress }
            .takeIf { it >= 0 } ?: 0
        spinnerDns.setSelection(currentIndex)

        spinnerDns.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedDnsAddress = TurkeyPresets.dnsOptions[position].address
                savePreferences()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun updateCustomArgsVisibility() {
        layoutCustomArgs.visibility = if (selectedPresetId == "custom") View.VISIBLE else View.GONE
    }

    private fun savePreferences() {
        prefs.edit()
            .putString("preset_id", selectedPresetId)
            .putString("dns_addr", selectedDnsAddress)
            .putString("custom_args", etCustomArgs.text?.toString().orEmpty())
            .apply()
    }

    private fun prepareAndStartVpn() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            launchVpnService()
        }
    }

    private fun launchVpnService() {
        val preset = TurkeyPresets.findById(selectedPresetId)
        val args = if (preset.id == "custom") {
            etCustomArgs.text?.toString().orEmpty().trim()
        } else {
            preset.args
        }

        val serviceIntent = Intent(this, GoodbyeDpiVpnService::class.java).apply {
            action = GoodbyeDpiVpnService.ACTION_START
            putExtra(GoodbyeDpiVpnService.EXTRA_ARGS, args)
            putExtra(GoodbyeDpiVpnService.EXTRA_DNS, selectedDnsAddress)
            putExtra(GoodbyeDpiVpnService.EXTRA_PRESET_NAME, preset.title)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    private fun stopVpnService() {
        val serviceIntent = Intent(this, GoodbyeDpiVpnService::class.java).apply {
            action = GoodbyeDpiVpnService.ACTION_STOP
        }
        startService(serviceIntent)
    }

    private fun renderState() {
        when (VpnState.state) {
            ConnectionState.DISCONNECTED -> {
                tvStatusTitle.text = "Bağlı Değil"
                tvStatusSubtitle.text = "Bir Türkiye ön ayarı seçip Bağlan'a dokun"
                btnToggle.text = "BAĞLAN"
            }
            ConnectionState.CONNECTING -> {
                tvStatusTitle.text = "Bağlanıyor..."
                tvStatusSubtitle.text = VpnState.activePresetName
                btnToggle.text = "DURDUR"
            }
            ConnectionState.CONNECTED -> {
                tvStatusTitle.text = "Bağlandı (Aktif)"
                tvStatusSubtitle.text = "${VpnState.activePresetName} • DNS: ${VpnState.activeDns}"
                btnToggle.text = "BAĞLANTIYI KES"
            }
            ConnectionState.ERROR -> {
                tvStatusTitle.text = "Bağlantı Hatası"
                tvStatusSubtitle.text = "Ayrıntılar için aşağıdaki günlüğe bak"
                btnToggle.text = "TEKRAR DENE"
            }
        }

        val logs = VpnState.getLogsText()
        tvLogs.text = if (logs.isBlank()) "Henüz günlük kaydı yok." else logs
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
