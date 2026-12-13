package com.gestura.app.island

import androidx.annotation.StringRes
import com.gestura.app.GesturePrefs
import com.gestura.app.R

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
    GESTURA(R.string.island_group_gestura, listOf(GesturePrefs.ISLAND_EV_UNLOCK, GesturePrefs.ISLAND_ACTIONS)),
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
