package com.example.apps

/** Per-app permission level chosen by the user in "Apps del Capitán". Default is NONE. */
enum class AppAccessLevel(val id: String, val label: String) {
    NONE("none", "Ninguno"),
    VIEW("view", "Ver"),
    CONTROL("control", "Controlar");

    fun allowsView(): Boolean = this != NONE
    fun allowsControl(): Boolean = this == CONTROL

    companion object {
        fun fromId(raw: String?): AppAccessLevel = entries.firstOrNull { it.id == raw } ?: NONE
    }
}

enum class AppAction { OPEN, READ_SCREEN, CLICK, TYPE, SCROLL, BACK }

sealed class AppAccessDecision {
    object Allow : AppAccessDecision()
    data class NeedsConfirmation(val reason: String) : AppAccessDecision()
    data class Deny(val reason: String) : AppAccessDecision()
}

/** Apps that are never read or controlled, whatever the user chose. Not editable by the model. */
object AppExclusionList {
    private val exactPackages = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.credentialmanager",
        "com.google.android.credentials"
    )

    private val keywords = listOf(
        "bank", "banco", "bhd", "banreservas", "scotiabank", "santander", "bbva",
        "pay", "wallet", "binance", "coinbase",
        "bitwarden", "1password", "keepass", "lastpass", "dashlane", "vault", "password",
        "authenticator", "authy", "totp"
    )

    fun isExcluded(packageName: String, selfPackage: String): Boolean {
        if (packageName.isBlank()) return true
        if (packageName == selfPackage) return true
        if (packageName in exactPackages) return true
        val lower = packageName.lowercase()
        return keywords.any { lower.contains(it) }
    }
}

/** Labels of controls that can cause an irreversible effect (send, pay, delete, install...). */
object AppSensitiveActions {
    private val words = listOf(
        "enviar", "send", "pagar", "pay", "comprar", "buy", "purchase",
        "borrar", "eliminar", "delete", "remove", "desinstalar", "uninstall",
        "instalar", "install", "publicar", "publish", "confirmar", "confirm",
        "transferir", "transfer", "retirar", "withdraw", "submit",
        "cerrar sesión", "sign out", "logout"
    )

    fun isSensitive(label: String): Boolean {
        val lower = label.lowercase()
        return words.any { lower.contains(it) }
    }
}

/**
 * Pure decision function: no Android types, so it can be fully unit-tested.
 * Order matters: exclusions win over any level, then the level gates the action,
 * then sensitive actions ask for confirmation when the app's profile requires it.
 */
object AppAccessPolicy {
    fun decide(
        action: AppAction,
        targetPackage: String,
        selfPackage: String,
        level: AppAccessLevel,
        confirmSensitive: Boolean,
        targetLabel: String = ""
    ): AppAccessDecision {
        if (AppExclusionList.isExcluded(targetPackage, selfPackage)) {
            return AppAccessDecision.Deny("La app $targetPackage está excluida por seguridad: nunca se lee ni se controla.")
        }
        val needsControl = AppAccessDecision.Deny(
            "Sin permiso de control para $targetPackage. Cambia su perfil a Controlar en Ajustes → Apps del Capitán."
        )
        return when (action) {
            AppAction.OPEN, AppAction.READ_SCREEN ->
                if (level.allowsView()) AppAccessDecision.Allow
                else AppAccessDecision.Deny("Sin permiso de lectura para $targetPackage. Cambia su perfil en Ajustes → Apps del Capitán.")
            AppAction.CLICK -> when {
                !level.allowsControl() -> needsControl
                confirmSensitive && AppSensitiveActions.isSensitive(targetLabel) ->
                    AppAccessDecision.NeedsConfirmation("Acción sensible en $targetPackage: \"$targetLabel\".")
                else -> AppAccessDecision.Allow
            }
            AppAction.TYPE -> when {
                !level.allowsControl() -> needsControl
                confirmSensitive -> AppAccessDecision.NeedsConfirmation("Escribir texto en $targetPackage.")
                else -> AppAccessDecision.Allow
            }
            AppAction.SCROLL, AppAction.BACK ->
                if (level.allowsControl()) AppAccessDecision.Allow else needsControl
        }
    }
}
