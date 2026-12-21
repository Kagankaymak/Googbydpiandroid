package com.goodbyedpi.turkey.model

data class DpiPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val args: String,
    val defaultDns: String
)

data class DnsOption(
    val id: String,
    val label: String,
    val address: String
)

object TurkeyPresets {
    const val SYSTEM_DNS = "system"
    const val SYSTEM_DNS_LABEL = "Ağ DNS'i (Otomatik)"

    val presets: List<DpiPreset> = listOf(
        DpiPreset(
            id = "default",
            title = "Varsayılan (Türk Telekom / Genel)",
            subtitle = "split + disorder + tlsrec + HTTP karıştırma",
            args = "--split 1+s --disorder 3+s --tlsrec 3+s --mod-http hcsmix,dcsmix",
            defaultDns = "77.88.8.8"
        ),
        DpiPreset(
            id = "alt",
            title = "Superonline Alternatif 1",
            subtitle = "disorder 3+s + tlsrec 3+s",
            args = "--disorder 3+s --tlsrec 3+s",
            defaultDns = "1.1.1.1"
        ),
        DpiPreset(
            id = "alt2",
            title = "Superonline Alternatif 2 / 4",
            subtitle = "split 1+s + disorder 3+s + HTTP karıştırma",
            args = "--split 1+s --disorder 3+s --mod-http hcsmix,dcsmix",
            defaultDns = "77.88.8.8"
        ),
        DpiPreset(
            id = "alt3",
            title = "Superonline Alternatif 3",
            subtitle = "disorder 1+s + tlsrec 1+s",
            args = "--disorder 1+s --tlsrec 1+s",
            defaultDns = "77.88.8.8"
        ),
        DpiPreset(
            id = "alt5",
            title = "Superonline Alternatif 5",
            subtitle = "split 1+s + tlsrec 1+s + HTTP karıştırma",
            args = "--split 1+s --tlsrec 1+s --mod-http hcsmix,dcsmix",
            defaultDns = "77.88.8.8"
        ),
        DpiPreset(
            id = "alt6",
            title = "Superonline Alternatif 6",
            subtitle = "split 1+s + tlsrec 1+s",
            args = "--split 1+s --tlsrec 1+s",
            defaultDns = "1.1.1.1"
        ),
        DpiPreset(
            id = "custom",
            title = "Özel Komut Satırı",
            subtitle = "Kendi ciadpi parametrelerini gir",
            args = "",
            defaultDns = "77.88.8.8"
        )
    )

    val dnsOptions: List<DnsOption> = listOf(
        DnsOption(SYSTEM_DNS, SYSTEM_DNS_LABEL, SYSTEM_DNS),
        DnsOption("yandex", "Yandex DNS (77.88.8.8)", "77.88.8.8"),
        DnsOption("cloudflare", "Cloudflare (1.1.1.1)", "1.1.1.1"),
        DnsOption("google", "Google DNS (8.8.8.8)", "8.8.8.8"),
        DnsOption("adguard", "AdGuard DNS (94.140.14.14)", "94.140.14.14")
    )

    fun findById(id: String): DpiPreset = presets.firstOrNull { it.id == id } ?: presets.first()
}
