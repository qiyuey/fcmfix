package com.kooritea.fcmfix

import com.kooritea.fcmfix.ui.AppEntry
import com.kooritea.fcmfix.ui.FcmAppFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FcmAppFilterTest {

    @Test
    fun detectsFcmReceivers() {
        assertTrue(FcmAppFilter.hasFcmReceiver(listOf("com.google.firebase.iid.FirebaseInstanceIdReceiver")))
        assertTrue(FcmAppFilter.hasFcmReceiver(emptyList(), listOf("com.google.android.c2dm.permission.SEND")))
        assertFalse(FcmAppFilter.hasFcmReceiver(listOf("com.google.android.gms.measurement.AppMeasurementReceiver")))
        assertFalse(FcmAppFilter.hasFcmReceiver(listOf("com.example.OtherReceiver")))
        assertFalse(FcmAppFilter.hasFcmReceiver(emptyList()))
    }

    @Test
    fun sortsAllowedFirstThenFcmThenAlphabetical() {
        val apps = listOf(
            AppEntry("Zebra", "com.z", includeFcm = false, icon = null),
            AppEntry("Beta", "com.b", includeFcm = true, icon = null),
            AppEntry("Alpha", "com.a", includeFcm = false, icon = null),
            AppEntry("Telegram", "org.telegram.messenger", includeFcm = true, icon = null),
        )
        val sorted = FcmAppFilter.filterAndSort(
            apps = apps,
            allowList = setOf("com.a"),
            query = "",
            onlyFcm = false,
            locale = Locale.US,
        )
        assertEquals(
            listOf("com.a", "com.b", "org.telegram.messenger", "com.z"),
            sorted.map { it.packageName },
        )
    }

    @Test
    fun filtersByQueryAndOnlyFcmKeepingAllowedApps() {
        val apps = listOf(
            AppEntry("Telegram", "org.telegram.messenger", includeFcm = true, icon = null),
            AppEntry("Edge", "com.microsoft.emmx", includeFcm = false, icon = null),
            AppEntry("Notes", "com.notes", includeFcm = false, icon = null),
        )
        val filtered = FcmAppFilter.filterAndSort(
            apps = apps,
            allowList = setOf("com.microsoft.emmx"),
            query = "",
            onlyFcm = true,
            locale = Locale.US,
        )
        assertEquals(
            listOf("com.microsoft.emmx", "org.telegram.messenger"),
            filtered.map { it.packageName },
        )

        val searched = FcmAppFilter.filterAndSort(
            apps = apps,
            allowList = emptySet(),
            query = "tele",
            onlyFcm = false,
            locale = Locale.US,
        )
        assertEquals(listOf("org.telegram.messenger"), searched.map { it.packageName })
    }
}
