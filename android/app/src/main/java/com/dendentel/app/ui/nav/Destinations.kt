package com.dendentel.app.ui.nav

/** 画面ルート定義（SCR-xx と対応）。 */
object Routes {
    const val HOME = "home"            // SCR-01
    const val CONTACTS = "contacts"    // SCR-02
    const val CONTACT_DETAIL = "contact/{id}"      // SCR-03
    const val CONTACT_EDIT = "contact_edit/{id}"   // id=0 で新規
    const val GROUPS = "groups"        // SCR-04
    const val HISTORY = "history"      // SCR-07
    const val TEMPLATES = "templates"  // SCR-09
    const val PRESETS = "presets"      // SCR-10
    const val STATS = "stats"          // SCR-13
    const val PERMISSIONS = "permissions" // SCR-15 の一部
    const val SETTINGS = "settings"    // SCR-15

    fun contactDetail(id: Long) = "contact/$id"
    fun contactEdit(id: Long) = "contact_edit/$id"
}
