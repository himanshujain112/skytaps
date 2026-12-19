package io.github.himanshujain112.skytaps.control

import org.junit.Assert.assertEquals
import org.junit.Test

class ActionPolicyTest {
    private val tap = Step(Kind.TAP, 0)
    private val type = Step(Kind.TYPE, 0, "how to delete a post and reset a password")
    private fun button(label: String, id: String = "") = Item(label, true, false, false, "", id)
    private fun field(label: String, id: String = "") = button(label, id).copy(editable = true)
    private fun caption(text: String) = button(text).copy(clickable = false)
    private fun screen(vararg items: Item, app: String = "example.app") = Screen(app, 1, items.toList())

    @Test fun geminiKeepsNavigationHandsFreeButCannotBypassAnIndependentRiskDecision() {
        val flagged = tap.copy(sensitive = true)
        assertEquals(Decision.RUN, liveDecision(flagged, screen(button("Play video")), true))
        assertEquals(Decision.REVIEW, liveDecision(flagged, screen(button("Play video")), false))
        assertEquals(Decision.RUN, liveDecision(type.copy(sensitive = true), screen(field("Search")), true))
        for (label in listOf("Send money", "Pay", "Delete", "Transfer", "Save changes", "Share"))
            assertEquals(label, Decision.REVIEW, liveDecision(flagged, screen(button(label)), true))
        assertEquals(Decision.BLOCK, liveDecision(flagged, screen(button("Allow")), true))
        assertEquals(Decision.BLOCK, liveDecision(flagged, screen(button("Open", "app:id/password")), true))
        assertEquals(Decision.REVIEW, liveDecision(flagged, screen(button("Play", "app:id/transfer")), true))
    }

    @Test fun ordinaryNavigationRuns() {
        val clock = screen(button("Alarm").copy(state = "checked"), button("Delete alarm"))
        assertEquals(Decision.RUN, decide(tap, clock))
        assertEquals(Decision.RUN, decide(Step(Kind.OPEN, text = "Google Pay"), clock))
        assertEquals(Decision.RUN, decide(Step(Kind.BACK), screen(button("Send"))))
        assertEquals(Decision.RUN, decide(tap, screen(button("Save"), caption("Set alarm"))))
    }

    @Test fun onlyTheTargetActionCounts() {
        val inbox = screen(button("Search"), button("Send"), button("Delete"), button("Allow"))
        assertEquals(Decision.RUN, decide(tap.copy(text = "Pay"), inbox))
        assertEquals(Decision.REVIEW, decide(tap.copy(target = 1, text = "Search"), inbox))
        assertEquals(Decision.RUN, decide(tap, screen(button("Cancel"), caption("Delete permanently?"))))
        assertEquals(Decision.RUN, decide(tap, screen(button("Save"), button("Delete"))))
    }

    @Test fun punctuationAndIdsIdentifyConsequences() {
        for (label in listOf("SEND!", "Post…", "Share via", "Delete photo", "Pay ₹500", "Buy now",
            "Place-order", "Check out", "Clear history", "Submit form", "Sign out", "Deactivate account")) {
            assertEquals(label, Decision.REVIEW, decide(tap, screen(button(label))))
        }
        for (id in listOf("action_send", "btnDeleteForever", "payButton", "place_order")) {
            assertEquals(id, Decision.REVIEW, decide(tap, screen(button("→", "app:id/$id"))))
        }
    }

    @Test fun avoidSubstringAndPackageMatches() {
        for (label in listOf("Sender", "Posters", "Shopping", "Playback", "Payroll", "Shared files", "Spinning")) {
            assertEquals(label, Decision.RUN, decide(tap, screen(button(label, "com.pay:id/title"))))
        }
    }

    @Test fun draftsAndQueriesAreNotSubmissions() {
        val search = field("Search", "shop:id/search_src_text").copy(fieldValue = "old query")
        assertEquals(Decision.RUN, decide(type, screen(search, button("Buy now"), app = "my.bank")))
        assertEquals(Decision.RUN, decide(type, screen(field("Message"), button("Send"))))
        assertEquals(Decision.RUN, decide(type, screen(field("Text field"), button("Post"))))
    }

    @Test fun sensitiveEditsUseLocalFieldMetadata() {
        for (item in listOf(field("Amount"), field("New email address"), field("Text field", "app:id/cardNumber"))) {
            assertEquals(item.label, Decision.REVIEW, decide(type, screen(item)))
        }
        assertEquals(Decision.REVIEW, decide(type, screen(field("Text field"), caption("Recipient"))))
    }

    @Test fun ambiguousActionsUseThePromptAppAndState() {
        assertEquals(Decision.REVIEW, decide(tap, screen(button("OK"), caption("Delete all messages?"))))
        assertEquals(Decision.REVIEW, decide(tap, screen(button("Next"), app = "example.wallet")))
        assertEquals(Decision.REVIEW, decide(tap, screen(button("Privacy").copy(state = "unchecked"))))
        assertEquals(Decision.RUN, decide(tap, screen(button("Privacy"))))
    }

    @Test fun credentialsAndPermissionsStayBlocked() {
        for (item in listOf(field("One-time code"), field("Text field", "app:id/otpInput"),
            field("Enter PIN"), field("Password"), field("CVV"))) {
            assertEquals(item.label, Decision.BLOCK, decide(type, screen(item)))
        }
        assertEquals(Decision.BLOCK, decide(tap, screen(button("Allow while using the app")), true))
        assertEquals(Decision.BLOCK, decide(tap, screen(button("OK"), caption("Grant camera permission?"))))
        assertEquals(Decision.BLOCK, decide(tap, screen(button("1"), caption("Enter your PIN"))))
        assertEquals(Decision.BLOCK, decide(tap, screen(button("Yes"), app = "com.android.permissioncontroller")))
    }

    @Test fun modelCanOnlyRaiseRisk() {
        assertEquals(Decision.REVIEW, decide(tap, screen(button("Alarm")), modelSensitive = true))
        assertEquals(Decision.REVIEW, decide(tap, screen(button("Pay")), modelSensitive = false))
        assertEquals(Decision.BLOCK, decide(tap, screen(button("Grant permission")), modelSensitive = true))
    }
}
