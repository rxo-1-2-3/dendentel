// dendentel Android プロジェクト設定
// [設計案] 現段階は G1（電話帳表示のみ）の最小構成。
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "dendentel"
include(":app")
// 録音とノイズ抑制（D-062）
include(":audio-recorder")
