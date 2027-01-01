package com.example.apps

import android.content.Context
import com.example.access.CapitainAccessibilityService
import com.example.data.CapitainRepository
import com.example.tools.ConsentCategory
import com.example.tools.PendingConfirmation
import com.example.tools.RiskLevel
import com.example.tools.ToolExecutionResult
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

/**
 * Model-facing handlers for the app layer. Every path goes through the consent check and AppAccessPolicy.
 * No handler here can change a profile: grants are written only by the Ajustes screen.
 */
class AppToolHandlers(
    private val context: Context,
    private val repository: CapitainRepository,
    private val engine: AppAccessEngine
) {
    companion object {
        const val TRANSPORT = "ACCESSIBILITY"
        const val MAX_TEXT_LENGTH = 500
        private const val FOREGROUND_WAIT_MS = 6_000L
    }

    suspend fun handle(
        toolName: String,
        args: JSONObject,
        argsJson: String,
        actor: String,
        modelUsed: String,
        confirmed: Boolean
    ): ToolExecutionResult {
        val auditArgs = redactedArgs(toolName, args)
        if (!repository.isConsentAccepted(ConsentCategory.APP_ACCESS.id)) {
            return deny(toolName, auditArgs, actor, modelUsed, "Requiere aceptar el consentimiento \"Acceso a apps del dispositivo\" en Privilegios.")
        }
        val pkg = args.optString("package").trim()
        return when (toolName) {
            "app_list" -> listApps(toolName, auditArgs, actor, modelUsed)
            "app_get_grant" -> getGrant(toolName, pkg, auditArgs, actor, modelUsed)
            "app_open" -> openApp(toolName, pkg, auditArgs, actor, modelUsed, confirmed)
            "app_read_screen" -> readScreen(toolName, pkg, auditArgs, actor, modelUsed, confirmed)
            "app_click" -> click(toolName, pkg, args.optString("label").trim(), argsJson, auditArgs, actor, modelUsed, confirmed)
            "app_type" -> type(toolName, pkg, args.optString("text"), argsJson, auditArgs, actor, modelUsed, confirmed)
            "app_scroll" -> scroll(toolName, pkg, args.optString("direction", "forward"), auditArgs, actor, modelUsed, confirmed)
            "app_back" -> back(toolName, pkg, auditArgs, actor, modelUsed, confirmed)
            else -> deny(toolName, auditArgs, actor, modelUsed, "Herramienta de apps desconocida: $toolName")
        }
    }

    private suspend fun listApps(toolName: String, auditArgs: String, actor: String, modelUsed: String): ToolExecutionResult {
        val self = context.packageName
        val apps = engine.listInstalledApps()
        val array = JSONArray()
        var withAccess = 0
        for (app in apps) {
            val grant = repository.getAppGrant(app.packageName)
            val level = AppAccessLevel.fromId(grant?.level)
            if (level != AppAccessLevel.NONE) withAccess++
            array.put(
                JSONObject()
                    .put("package", app.packageName)
                    .put("label", app.label)
                    .put("system", app.system)
                    .put("level", level.id)
                    .put("excluded", AppExclusionList.isExcluded(app.packageName, self))
            )
        }
        val payload = JSONObject()
            .put("apps", array)
            .put("accessibility_enabled", engine.isServiceEnabled())
            .put("accessibility_connected", engine.isServiceConnected())
        val summary = "${apps.size} apps instaladas; $withAccess con perfil de acceso."
        audit(actor, toolName, auditArgs, modelUsed, "OK", summary)
        return ToolExecutionResult.Completed(summary, payload.toString(), TRANSPORT)
    }

    private suspend fun getGrant(toolName: String, pkg: String, auditArgs: String, actor: String, modelUsed: String): ToolExecutionResult {
        if (pkg.isBlank()) return deny(toolName, auditArgs, actor, modelUsed, "Indica el paquete de la app.")
        val grant = repository.getAppGrant(pkg)
        val level = AppAccessLevel.fromId(grant?.level)
        val payload = JSONObject()
            .put("package", pkg)
            .put("level", level.id)
            .put("confirm_sensitive", grant?.confirmSensitive ?: true)
            .put("excluded", AppExclusionList.isExcluded(pkg, context.packageName))
        val summary = "Perfil de $pkg: ${level.label}."
        audit(actor, toolName, auditArgs, modelUsed, "OK", summary)
        return ToolExecutionResult.Completed(summary, payload.toString(), TRANSPORT)
    }

    private suspend fun openApp(toolName: String, pkg: String, auditArgs: String, actor: String, modelUsed: String, confirmed: Boolean): ToolExecutionResult {
        val decision = authorize(AppAction.OPEN, pkg, "", confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        decision.pendingOrNull(toolName, auditArgs, "Abrir app")?.let { return it }
        if (!engine.openApp(pkg)) {
            return deny(toolName, auditArgs, actor, modelUsed, "$pkg no tiene una pantalla de inicio que abrir.")
        }
        val label = engine.labelFor(pkg)
        val verified = waitForForeground(pkg)
        val summary = if (verified) {
            "$label abierta y en primer plano."
        } else if (!engine.isServiceConnected()) {
            "$label abierta. No puedo verificar su pantalla: el servicio de accesibilidad no está activo."
        } else {
            "$label abierta, pero aún no está en primer plano."
        }
        audit(actor, toolName, auditArgs, modelUsed, "OK", summary)
        return ToolExecutionResult.Completed(summary, JSONObject().put("package", pkg).put("foreground", verified).toString(), TRANSPORT)
    }

    private suspend fun readScreen(toolName: String, pkg: String, auditArgs: String, actor: String, modelUsed: String, confirmed: Boolean): ToolExecutionResult {
        val decision = authorize(AppAction.READ_SCREEN, pkg, "", confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        val service = CapitainAccessibilityService.connected
            ?: return deny(toolName, auditArgs, actor, modelUsed, "Activa el servicio de accesibilidad en Ajustes → Apps del Capitán.")
        if (service.activeWindowPackage() != pkg) {
            return deny(toolName, auditArgs, actor, modelUsed, "$pkg no está en primer plano. Usa app_open primero.")
        }
        val nodes = service.readActiveWindow()
        val payload = ScreenSnapshot.render(pkg, nodes)
        val summary = "Pantalla de $pkg leída: ${payload.getJSONArray("elements").length()} elementos."
        audit(actor, toolName, auditArgs, modelUsed, "OK", "$summary Protegidos: ${payload.getInt("protected_fields")}")
        return ToolExecutionResult.Completed(summary, payload.toString(), TRANSPORT)
    }

    private suspend fun click(
        toolName: String, pkg: String, label: String, argsJson: String, auditArgs: String,
        actor: String, modelUsed: String, confirmed: Boolean
    ): ToolExecutionResult {
        if (label.isBlank()) return deny(toolName, auditArgs, actor, modelUsed, "Indica el texto del elemento a pulsar en 'label'.")
        val decision = authorize(AppAction.CLICK, pkg, label, confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        decision.pendingOrNull(toolName, argsJson, "Pulsar en $pkg")?.let { return it }
        val service = foregroundService(pkg) ?: return deny(toolName, auditArgs, actor, modelUsed, "$pkg no está en primer plano o el servicio no está activo.")
        val ok = service.clickByLabel(label)
        val summary = if (ok) "Pulsé \"$label\" en $pkg." else "No encontré un elemento pulsable con \"$label\" en $pkg."
        audit(actor, toolName, auditArgs, modelUsed, if (ok) "OK" else "NOT_FOUND", summary)
        return if (ok) ToolExecutionResult.Completed(summary, JSONObject().put("clicked", label).toString(), TRANSPORT)
        else ToolExecutionResult.Denied(summary)
    }

    private suspend fun type(
        toolName: String, pkg: String, text: String, argsJson: String, auditArgs: String,
        actor: String, modelUsed: String, confirmed: Boolean
    ): ToolExecutionResult {
        if (text.isBlank()) return deny(toolName, auditArgs, actor, modelUsed, "El texto a escribir está vacío.")
        if (text.length > MAX_TEXT_LENGTH) return deny(toolName, auditArgs, actor, modelUsed, "Texto demasiado largo (máximo $MAX_TEXT_LENGTH caracteres).")
        val decision = authorize(AppAction.TYPE, pkg, "", confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        decision.pendingOrNull(toolName, argsJson, "Escribir en $pkg")?.let { return it }
        val service = foregroundService(pkg) ?: return deny(toolName, auditArgs, actor, modelUsed, "$pkg no está en primer plano o el servicio no está activo.")
        val ok = service.typeIntoFirstEditable(text)
        val summary = if (ok) "Texto escrito en $pkg (${text.length} caracteres)." else "No hay un campo editable disponible en $pkg."
        audit(actor, toolName, auditArgs, modelUsed, if (ok) "OK" else "NOT_FOUND", summary)
        return if (ok) ToolExecutionResult.Completed(summary, JSONObject().put("typed_chars", text.length).toString(), TRANSPORT)
        else ToolExecutionResult.Denied(summary)
    }

    private suspend fun scroll(
        toolName: String, pkg: String, direction: String, auditArgs: String,
        actor: String, modelUsed: String, confirmed: Boolean
    ): ToolExecutionResult {
        val decision = authorize(AppAction.SCROLL, pkg, "", confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        val service = foregroundService(pkg) ?: return deny(toolName, auditArgs, actor, modelUsed, "$pkg no está en primer plano o el servicio no está activo.")
        val forward = direction != "backward"
        val ok = service.scroll(forward)
        val summary = if (ok) "Desplazado ${if (forward) "hacia abajo" else "hacia arriba"} en $pkg." else "No hay nada que desplazar en $pkg."
        audit(actor, toolName, auditArgs, modelUsed, if (ok) "OK" else "NOT_FOUND", summary)
        return if (ok) ToolExecutionResult.Completed(summary, JSONObject().put("scrolled", true).toString(), TRANSPORT)
        else ToolExecutionResult.Denied(summary)
    }

    private suspend fun back(toolName: String, pkg: String, auditArgs: String, actor: String, modelUsed: String, confirmed: Boolean): ToolExecutionResult {
        val decision = authorize(AppAction.BACK, pkg, "", confirmed)
        decision.denyOrNull(toolName, auditArgs, actor, modelUsed)?.let { return it }
        val service = foregroundService(pkg) ?: return deny(toolName, auditArgs, actor, modelUsed, "$pkg no está en primer plano o el servicio no está activo.")
        val ok = service.goBack()
        val summary = if (ok) "Atrás en $pkg." else "Android no aceptó la acción atrás."
        audit(actor, toolName, auditArgs, modelUsed, if (ok) "OK" else "ERROR", summary)
        return if (ok) ToolExecutionResult.Completed(summary, JSONObject().put("back", true).toString(), TRANSPORT)
        else ToolExecutionResult.Denied(summary)
    }

    // ---- shared helpers -------------------------------------------------------------------

    private suspend fun authorize(action: AppAction, pkg: String, label: String, confirmed: Boolean): AppAccessDecision {
        val grant = repository.getAppGrant(pkg)
        val level = AppAccessLevel.fromId(grant?.level)
        val decision = AppAccessPolicy.decide(
            action = action,
            targetPackage = pkg,
            selfPackage = context.packageName,
            level = level,
            confirmSensitive = grant?.confirmSensitive ?: true,
            targetLabel = label
        )
        return if (decision is AppAccessDecision.NeedsConfirmation && confirmed) AppAccessDecision.Allow else decision
    }

    private fun foregroundService(pkg: String): CapitainAccessibilityService? {
        val service = CapitainAccessibilityService.connected ?: return null
        return if (service.activeWindowPackage() == pkg) service else null
    }

    private suspend fun waitForForeground(pkg: String): Boolean {
        var waited = 0L
        while (waited < FOREGROUND_WAIT_MS) {
            if (CapitainAccessibilityService.foregroundPackage == pkg) return true
            if (!engine.isServiceConnected()) return false
            delay(250L)
            waited += 250L
        }
        return false
    }

    /** Never write typed text into the audit log: keep only its length. */
    private fun redactedArgs(toolName: String, args: JSONObject): String {
        val copy = JSONObject(args.toString())
        if (toolName == "app_type" && copy.has("text")) {
            copy.put("text", "[${args.optString("text").length} caracteres]")
        }
        return copy.toString()
    }

    private suspend fun AppAccessDecision.denyOrNull(toolName: String, auditArgs: String, actor: String, modelUsed: String): ToolExecutionResult? =
        if (this is AppAccessDecision.Deny) deny(toolName, auditArgs, actor, modelUsed, reason) else null

    private fun AppAccessDecision.pendingOrNull(toolName: String, argsJson: String, title: String): ToolExecutionResult? =
        if (this is AppAccessDecision.NeedsConfirmation) {
            ToolExecutionResult.NeedsConfirmation(
                PendingConfirmation(
                    id = "${toolName}_${System.currentTimeMillis()}",
                    toolName = toolName,
                    argsJson = argsJson,
                    title = title,
                    description = reason,
                    risk = RiskLevel.MEDIUM,
                    requiresBiometric = false
                )
            )
        } else null

    private suspend fun deny(toolName: String, auditArgs: String, actor: String, modelUsed: String, reason: String): ToolExecutionResult {
        audit(actor, toolName, auditArgs, modelUsed, "DENIED", reason)
        return ToolExecutionResult.Denied(reason)
    }

    private suspend fun audit(actor: String, toolName: String, auditArgs: String, modelUsed: String, status: String, detail: String) {
        repository.appendAudit(actor, toolName, auditArgs, modelUsed, TRANSPORT, status, detail.take(160))
    }
}
