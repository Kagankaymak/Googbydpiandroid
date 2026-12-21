APP_ABI := arm64-v8a armeabi-v7a
APP_PLATFORM := android-21
APP_CFLAGS := -DPKGNAME=com/goodbyedpi/turkey/core -DCLSNAME=TProxyService
APP_LDFLAGS := -Wl,-z,max-page-size=16384
