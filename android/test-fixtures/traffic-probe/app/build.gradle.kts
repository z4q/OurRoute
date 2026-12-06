plugins { id("com.android.application") }
android {
    namespace = "my.ourtech.trafficprobe"
    compileSdk = 36
    defaultConfig { minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1" }
    flavorDimensions += "route"
    productFlavors {
        create("selected") { dimension = "route"; applicationId = "my.ourtech.probe.selected"; resValue("string", "app_label", "OurRoute Probe Selected") }
        create("unselected") { dimension = "route"; applicationId = "my.ourtech.probe.unselected"; resValue("string", "app_label", "OurRoute Probe Unselected") }
    }
}
