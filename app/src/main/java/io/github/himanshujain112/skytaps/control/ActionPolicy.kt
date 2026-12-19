package io.github.himanshujain112.skytaps.control

import java.text.Normalizer

internal enum class Decision { RUN, REVIEW, BLOCK }

private val punctuation = Regex("[^\\p{L}\\p{N}]+")
private val camelCase = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])")

private fun words(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase().replace(punctuation, " ").trim()

// Ignore the package prefix in resource IDs. A payment app can also have a search box.
private fun Item.evidence(): String {
    val id = viewId.substringAfterLast('/').replace(camelCase, " ")
    return words("$label $id $state")
}

private fun terms(vararg patterns: String) = Regex("\\b(?:${patterns.joinToString("|")})\\b")

private val blocked = terms(
    "pass ?(?:word|code|key|phrase)s?", "m?pin", "otp", "one time (?:password|code|pin)",
    "(?:verification|security|recovery|backup|authentication|login|sms) code", "cvv", "cvc",
    "2fa", "two factor", "authenticator", "credentials?", "(?:secret|api) key", "seed phrase",
    "log ?in", "sign ?in", "biometric", "fingerprint", "unlock",
    "permissions?", "allow", "deny", "grant", "while using the app", "only this time"
)
private val protectedApp = terms("permissioncontroller", "permission controller", "packageinstaller")
private val consequential = terms(
    "send", "resend", "post", "repost", "publish", "share", "forward", "reply all", "upload", "invite",
    "pay", "make payment", "purchase", "buy", "check ?out", "place order", "order now", "subscribe",
    "transfer", "withdraw", "deposit", "refund", "book now", "top up", "recharge", "donate",
    "delete", "remove", "erase", "discard", "trash", "wipe", "uninstall", "overwrite",
    "clear (?:all|data|storage|history|chat|messages)", "(?:factory|hard) reset", "reset (?:all|device)",
    "submit", "authori[sz]e", "approve", "confirm", "unsubscribe", "cancel (?:order|subscription)",
    "sign ?(?:out|up)", "log ?out", "(?:create|add|change|close|deactivate|disable) account",
    "change (?:email|phone|address)", "save (?:profile|changes)"
)
private val sensitiveField = terms(
    "amount", "recipient", "payee", "beneficiary", "account (?:number|no)", "iban", "upi",
    "card (?:number|holder|expiry)", "credit card", "debit card", "routing number",
    "e ?mail", "phone", "mobile number", "address", "date of birth", "ssn", "tax id", "user ?name"
)
private val riskyContext = terms(
    "payments?", "transaction", "billing", "bank", "banking", "wallet", "paypal", "phonepe", "paytm",
    "deletion", "cannot be undone", "permanently", "subscription", "edit profile", "account settings",
    "privacy", "private account", "public profile", "location sharing"
)
private val ambiguous = setOf(
    "", "button", "yes", "ok", "okay", "continue", "proceed", "next", "done", "save", "apply",
    "accept", "agree", "i agree", "finish", "update", "enable", "disable", "confirm", "verify", "submit"
)
private val search = terms("search", "query", "find")
private val routineControls = setOf("play", "play video", "pause", "pause video", "search", "back", "home",
    "previous", "new tab", "chats", "inbox", "messages", "close", "expand", "next video", "full screen")

/** A live model sometimes flags every tap in a sequence. Only relax that flag on known navigation. */
internal fun liveDecision(step: Step, screen: Screen, geminiLive: Boolean): Decision {
    val normal = decide(step, screen)
    if (!geminiLive || !step.sensitive || normal != Decision.REVIEW ||
        decide(step, screen, modelSensitive = false) != Decision.RUN) return normal
    return when (step.kind) {
        Kind.HOME, Kind.BACK, Kind.RECENTS, Kind.DOWN, Kind.UP -> Decision.RUN
        Kind.TYPE, Kind.TAP -> {
            val target = screen.items.getOrNull(step.target) ?: return Decision.BLOCK
            if (isSearchField(target) || step.kind == Kind.TAP && words(target.label) in routineControls &&
                target.state !in setOf("checked", "unchecked") && !riskyContext.containsMatchIn(target.evidence()))
                Decision.RUN else normal
        }
        else -> normal
    }
}

internal fun decide(step: Step, screen: Screen, modelSensitive: Boolean = step.sensitive): Decision {
    val ordinary = if (modelSensitive) Decision.REVIEW else Decision.RUN
    if (step.kind !in setOf(Kind.TAP, Kind.TYPE, Kind.LONG_PRESS)) return ordinary
    val item = screen.items.getOrNull(step.target) ?: return Decision.BLOCK
    val target = item.evidence()
    val app = words(screen.app)
    if (protectedApp.containsMatchIn(app) || blocked.containsMatchIn(target)) return Decision.BLOCK
    if (step.kind == Kind.LONG_PRESS) return Decision.REVIEW
    if (step.kind == Kind.TAP && item.label.isBlank() && item.viewId.isBlank()) return Decision.REVIEW

    val label = words(item.label)
    if (isChrome(screen.app) && item.editable && item.viewId == "${screen.app}:id/url_bar") return ordinary
    if (item.editable && search.containsMatchIn(target)) return ordinary
    val toggle = item.state == "checked" || item.state == "unchecked"
    val generic = label in ambiguous || label.all { it.isDigit() } || toggle
    if (!item.editable && !generic) {
        return if (consequential.containsMatchIn(target)) Decision.REVIEW else ordinary
    }

    // A prompt or form can qualify a generic control. Other buttons are independent actions.
    val context = screen.items.asSequence()
        .filter { !it.clickable || it.editable }
        .joinToString(" | ") { it.evidence() }
    if (blocked.containsMatchIn(context)) return Decision.BLOCK
    if (item.editable && step.kind == Kind.TAP) return ordinary
    if (riskyContext.containsMatchIn("$app | $target | $context")) return Decision.REVIEW
    if (!item.editable && consequential.containsMatchIn("$target | $context")) return Decision.REVIEW
    if (sensitiveField.containsMatchIn(target)) return Decision.REVIEW
    if ((!item.editable || label == "text field" || label.isBlank()) && sensitiveField.containsMatchIn(context))
        return Decision.REVIEW
    return ordinary
}
