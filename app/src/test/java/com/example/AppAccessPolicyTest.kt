package com.example

import com.example.apps.AppAccessDecision
import com.example.apps.AppAccessLevel
import com.example.apps.AppAccessPolicy
import com.example.apps.AppAction
import com.example.apps.AppExclusionList
import com.example.apps.AppSensitiveActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAccessPolicyTest {
    private val self = "com.example.capitain"
    private val chat = "com.example.chat"

    private fun decide(
        action: AppAction,
        level: AppAccessLevel,
        pkg: String = chat,
        confirm: Boolean = true,
        label: String = ""
    ) = AppAccessPolicy.decide(action, pkg, self, level, confirm, label)

    @Test
    fun levelNone_deniesEveryAction() {
        AppAction.values().forEach { action ->
            assertTrue("$action should be denied", decide(action, AppAccessLevel.NONE) is AppAccessDecision.Deny)
        }
    }

    @Test
    fun levelView_allowsOnlyOpenAndRead() {
        assertEquals(AppAccessDecision.Allow, decide(AppAction.OPEN, AppAccessLevel.VIEW))
        assertEquals(AppAccessDecision.Allow, decide(AppAction.READ_SCREEN, AppAccessLevel.VIEW))
        listOf(AppAction.CLICK, AppAction.TYPE, AppAction.SCROLL, AppAction.BACK).forEach { action ->
            assertTrue("$action must need Controlar", decide(action, AppAccessLevel.VIEW) is AppAccessDecision.Deny)
        }
    }

    @Test
    fun levelControl_allowsNonSensitiveClick_andAsksForSensitive() {
        assertEquals(AppAccessDecision.Allow, decide(AppAction.CLICK, AppAccessLevel.CONTROL, label = "Abrir perfil"))
        assertTrue(decide(AppAction.CLICK, AppAccessLevel.CONTROL, label = "Enviar") is AppAccessDecision.NeedsConfirmation)
        assertEquals(
            AppAccessDecision.Allow,
            decide(AppAction.CLICK, AppAccessLevel.CONTROL, confirm = false, label = "Enviar")
        )
    }

    @Test
    fun typing_alwaysAsksWhenConfirmationIsOn() {
        assertTrue(decide(AppAction.TYPE, AppAccessLevel.CONTROL) is AppAccessDecision.NeedsConfirmation)
        assertEquals(AppAccessDecision.Allow, decide(AppAction.TYPE, AppAccessLevel.CONTROL, confirm = false))
    }

    @Test
    fun excludedPackages_areDeniedEvenWithControl() {
        listOf(
            "com.android.settings",
            "com.android.packageinstaller",
            "com.paypal.android.p2pmobile",
            "com.bancobhd.app",
            "com.example.authenticator",
            "com.google.android.apps.walletnfcrel",
            "com.bitwarden.mobile"
        ).forEach { pkg ->
            assertTrue("$pkg should be excluded", AppExclusionList.isExcluded(pkg, self))
            assertTrue(
                "$pkg must be denied with CONTROL",
                decide(AppAction.CLICK, AppAccessLevel.CONTROL, pkg = pkg, label = "Ver") is AppAccessDecision.Deny
            )
        }
    }

    @Test
    fun ownPackage_andBlankPackage_areNeverControlled() {
        assertTrue(AppExclusionList.isExcluded(self, self))
        assertTrue(AppExclusionList.isExcluded("", self))
        assertTrue(decide(AppAction.READ_SCREEN, AppAccessLevel.CONTROL, pkg = self) is AppAccessDecision.Deny)
    }

    @Test
    fun sensitiveLabels_areDetectedInSpanishAndEnglish() {
        listOf("Enviar", "Pagar ahora", "Borrar chat", "Send", "Purchase", "Desinstalar").forEach {
            assertTrue("$it should be sensitive", AppSensitiveActions.isSensitive(it))
        }
        listOf("Aceptar", "Abrir perfil", "Siguiente", "Me gusta").forEach {
            assertTrue("$it should not be sensitive", !AppSensitiveActions.isSensitive(it))
        }
    }

    @Test
    fun levelFromId_defaultsToNone() {
        assertEquals(AppAccessLevel.NONE, AppAccessLevel.fromId(null))
        assertEquals(AppAccessLevel.NONE, AppAccessLevel.fromId("garbage"))
        assertEquals(AppAccessLevel.VIEW, AppAccessLevel.fromId("view"))
        assertEquals(AppAccessLevel.CONTROL, AppAccessLevel.fromId("control"))
    }
}
