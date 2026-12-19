// SPDX-License-Identifier: AGPL-3.0-or-later
// MobileRun Portal, Copyright (C) 2025 Niels Schmidt and contributors.
// Modified for Skytaps by Skytaps contributors on 2026-12-19. See NOTICE.md.

package io.github.himanshujain112.skytaps.skydive

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ManifestTest {
    @Test
    fun systemVoiceEngineIsVisible() {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val queries = doc.getElementsByTagName("queries").item(0) as Element
        val actions = queries.getElementsByTagName("action")
        val names = (0 until actions.length).map {
            (actions.item(it) as Element).getAttributeNS("http://schemas.android.com/apk/res/android", "name")
        }
        assertTrue("android.intent.action.TTS_SERVICE" in names)
    }
}
