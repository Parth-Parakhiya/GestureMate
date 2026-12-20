package com.gesturemate.app.island

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertGroupsTest {

    @Test fun everyAlertInExactlyOneGroup() {
        val grouped = AlertGroup.entries.flatMap { it.keys }
        assertEquals(ALL_ALERT_KEYS.sorted(), grouped.sorted())
        assertEquals(17, grouped.size)
    }

    @Test fun groupsUseTheStoredKeys() = assertEquals(
        listOf("island_ev_charging", "island_ev_battery", "island_ev_usb"),
        AlertGroup.BATTERY.keys,
    )

    @Test fun groupsInOrder() {
        assertEquals(
            listOf("island_ev_headphones", "island_ev_bluetooth", "island_ev_airplane", "island_ev_wifi", "island_ev_vpn"),
            AlertGroup.CONNECTIONS.keys,
        )
        assertEquals(
            listOf(
                "island_ev_ringer", "island_ev_dnd", "island_ev_torch", "island_ev_rotate",
                "island_ev_brightness", "island_ev_dark", "island_volume",
            ),
            AlertGroup.SOUND_DISPLAY.keys,
        )
        assertEquals(listOf("island_ev_unlock", "island_actions"), AlertGroup.GESTUREMATE.keys)
    }

    @Test fun countsTheOnesThatAreOn() = assertEquals(4, onCount({ it != "island_ev_wifi" }, AlertGroup.CONNECTIONS))
}
