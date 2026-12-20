package com.gesturemate.app.island

import androidx.annotation.StringRes
import com.gesturemate.app.GesturePrefs
import com.gesturemate.app.R

/**
 * The island's one-line alerts, in groups the way Pixel's Settings groups things: each group is a
 * row on the island page with "3 of 5 on", and opens a page of its own. The keys are the stored
 * switches, unchanged.
 */
enum class AlertGroup(@StringRes val title: Int, val keys: List<String>) {
    BATTERY(
        R.string.island_group_battery,
        listOf(GesturePrefs.ISLAND_EV_CHARGING, GesturePrefs.ISLAND_EV_BATTERY, GesturePrefs.ISLAND_EV_USB),
    ),
    CONNECTIONS(
        R.string.island_group_connections,
        listOf(
            GesturePrefs.ISLAND_EV_HEADPHONES, GesturePrefs.ISLAND_EV_BLUETOOTH, GesturePrefs.ISLAND_EV_AIRPLANE,
            GesturePrefs.ISLAND_EV_WIFI, GesturePrefs.ISLAND_EV_VPN,
        ),
    ),
    SOUND_DISPLAY(
        R.string.island_group_sound,
        listOf(
            GesturePrefs.ISLAND_EV_RINGER, GesturePrefs.ISLAND_EV_DND, GesturePrefs.ISLAND_EV_TORCH,
            GesturePrefs.ISLAND_EV_ROTATE, GesturePrefs.ISLAND_EV_BRIGHTNESS, GesturePrefs.ISLAND_EV_DARK,
            GesturePrefs.ISLAND_VOLUME,
        ),
    ),
    GESTUREMATE(R.string.island_group_gesturemate, listOf(GesturePrefs.ISLAND_EV_UNLOCK, GesturePrefs.ISLAND_ACTIONS)),
}

/** Every alert switch, in the order the island page listed them before they were grouped. */
val ALL_ALERT_KEYS: List<String> = listOf(
    GesturePrefs.ISLAND_EV_CHARGING, GesturePrefs.ISLAND_EV_BATTERY, GesturePrefs.ISLAND_EV_HEADPHONES,
    GesturePrefs.ISLAND_EV_RINGER, GesturePrefs.ISLAND_EV_DND, GesturePrefs.ISLAND_EV_TORCH,
    GesturePrefs.ISLAND_EV_UNLOCK, GesturePrefs.ISLAND_EV_AIRPLANE, GesturePrefs.ISLAND_EV_WIFI,
    GesturePrefs.ISLAND_EV_VPN, GesturePrefs.ISLAND_EV_ROTATE, GesturePrefs.ISLAND_EV_BRIGHTNESS,
    GesturePrefs.ISLAND_EV_DARK, GesturePrefs.ISLAND_EV_BLUETOOTH, GesturePrefs.ISLAND_EV_USB,
    GesturePrefs.ISLAND_VOLUME, GesturePrefs.ISLAND_ACTIONS,
)

/** How many of [group]'s alerts are on, for its "3 of 5 on". */
fun onCount(on: (String) -> Boolean, group: AlertGroup): Int = group.keys.count(on)

/** An alert switch's title and its line under it, if any: shared by its row and the search index. */
fun alertStrings(key: String): Pair<Int, Int?> = when (key) {
    GesturePrefs.ISLAND_EV_CHARGING -> R.string.island_charging to null
    GesturePrefs.ISLAND_EV_BATTERY -> R.string.island_battery_low to null
    GesturePrefs.ISLAND_EV_HEADPHONES -> R.string.island_headphones to null
    GesturePrefs.ISLAND_EV_RINGER -> R.string.island_ev_ringer to null
    GesturePrefs.ISLAND_EV_DND -> R.string.island_ev_dnd to null
    GesturePrefs.ISLAND_EV_TORCH -> R.string.island_ev_torch to null
    GesturePrefs.ISLAND_EV_UNLOCK -> R.string.island_ev_unlock to R.string.island_ev_unlock_sub
    GesturePrefs.ISLAND_EV_AIRPLANE -> R.string.island_ev_airplane to null
    GesturePrefs.ISLAND_EV_WIFI -> R.string.island_ev_wifi to null
    GesturePrefs.ISLAND_EV_VPN -> R.string.island_ev_vpn to null
    GesturePrefs.ISLAND_EV_ROTATE -> R.string.island_ev_rotate to null
    GesturePrefs.ISLAND_EV_BRIGHTNESS -> R.string.island_ev_brightness to null
    GesturePrefs.ISLAND_EV_DARK -> R.string.island_ev_dark to null
    GesturePrefs.ISLAND_EV_BLUETOOTH -> R.string.island_ev_bluetooth to R.string.island_ev_bluetooth_sub
    GesturePrefs.ISLAND_EV_USB -> R.string.island_ev_usb to R.string.island_ev_usb_sub
    GesturePrefs.ISLAND_VOLUME -> R.string.island_volume to R.string.island_volume_sub
    GesturePrefs.ISLAND_ACTIONS -> R.string.island_ev_actions to R.string.island_ev_actions_sub
    else -> error("not an alert: $key")
}
