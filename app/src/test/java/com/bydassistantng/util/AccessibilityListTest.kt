package com.bydassistantng.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The list of accessibility services is shared with other apps and the head unit: only our own entry may change. */
class AccessibilityListTest {
    private val pkg = "com.bydassistantng"
    private val cls = "com.bydassistantng.service.SelfStartService"
    private val wheel = "com.bydassistantng/com.bydassistantng.service.WheelKeyService"
    private val others = "com.byd.statusbar/.StatusService:$wheel:com.other.app/com.other.app.Service"

    @Test
    fun addingKeepsEveryOtherEntryAsItIs() {
        assertEquals("$others:$pkg/$cls", AccessibilityList.with(others, pkg, cls))
        assertEquals("$pkg/$cls", AccessibilityList.with("", pkg, cls))
    }

    @Test
    fun oursIsNamedOnce() {
        val twice = AccessibilityList.with(AccessibilityList.with(others, pkg, cls), pkg, cls)
        assertEquals("$others:$pkg/$cls", twice)
        // Android may name a class in the package by its short form.
        assertEquals("$pkg/$cls", AccessibilityList.with("$pkg/.service.SelfStartService", pkg, cls))
    }

    @Test
    fun takingItOutLeavesTheOthers() {
        assertEquals(others, AccessibilityList.without("$others:$pkg/$cls", pkg, cls))
        assertEquals(others, AccessibilityList.without("$pkg/.service.SelfStartService:$others", pkg, cls))
        assertEquals("", AccessibilityList.without("$pkg/$cls", pkg, cls))
    }

    @Test
    fun itIsFoundInEitherForm() {
        assertTrue(AccessibilityList.contains("$others:$pkg/$cls", pkg, cls))
        assertTrue(AccessibilityList.contains("$pkg/.service.SelfStartService", pkg, cls))
        // The development build's entry, another of our services and a broken entry are not this one.
        assertFalse(AccessibilityList.contains("$pkg.dev/$cls", pkg, cls))
        assertFalse(AccessibilityList.contains(others, pkg, cls))
        assertFalse(AccessibilityList.contains("null", pkg, cls))
        assertFalse(AccessibilityList.contains("$pkg/", pkg, cls))
    }
}
