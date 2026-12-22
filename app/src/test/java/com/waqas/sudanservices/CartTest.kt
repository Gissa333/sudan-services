package com.waqas.sudanservices

import com.waqas.sudanservices.data.Cart
import com.waqas.sudanservices.data.Product
import com.waqas.sudanservices.data.ServiceType
import com.waqas.sudanservices.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CartTest {

    private val tomato = Product("p1", "طماطم", "كيلو", 3_000, "خضار")
    private val rice = Product("p2", "أرز", "كيلو", 4_500, "مواد غذائية")
    private val store = Store(
        "s1", "بقالة الاختبار", ServiceType.GROCERY, "الخرطوم — الرياض",
        4.5, 30, 2_000, 5_000, "اختبار", listOf(tomato, rice)
    )
    private val otherStore = store.copy(id = "s2", name = "بقالة أخرى")

    @Test
    fun addAndDecrementQuantities() {
        val cart = Cart()
        cart.add(store, tomato)
        cart.add(store, tomato)
        cart.add(store, rice)
        assertEquals(2, cart.quantityOf("p1"))
        assertEquals(3, cart.itemCount)
        assertEquals(10_500L, cart.subtotal)

        cart.decrement("p1")
        assertEquals(1, cart.quantityOf("p1"))
        cart.decrement("p1")
        assertEquals(0, cart.quantityOf("p1"))
        assertEquals(4_500L, cart.subtotal)
    }

    @Test
    fun deliveryFeeAndFreeThreshold() {
        val cart = Cart()
        cart.add(store, tomato)
        assertEquals(2_000L, cart.deliveryFee)
        assertEquals(5_000L, cart.total)

        // بلوغ حد الإعفاء يجعل التوصيل مجانيًا.
        repeat(19) { cart.add(store, tomato) }
        assertEquals(60_000L, cart.subtotal)
        assertEquals(0L, cart.deliveryFee)
        assertEquals(60_000L, cart.total)
    }

    @Test
    fun minOrderTracking() {
        val cart = Cart()
        assertFalse(cart.meetsMinOrder)
        cart.add(store, tomato)
        assertEquals(2_000L, cart.missingForMinOrder)
        assertFalse(cart.meetsMinOrder)
        cart.add(store, rice)
        assertEquals(0L, cart.missingForMinOrder)
        assertTrue(cart.meetsMinOrder)
    }

    @Test
    fun switchingStoreClearsCart() {
        val cart = Cart()
        cart.add(store, tomato)
        val cleared = cart.add(otherStore, rice)
        assertTrue(cleared)
        assertEquals("s2", cart.store?.id)
        assertEquals(1, cart.itemCount)
        assertEquals(4_500L, cart.subtotal)
    }

    @Test
    fun emptyCartHasNoFees() {
        val cart = Cart()
        assertTrue(cart.isEmpty)
        assertEquals(0L, cart.deliveryFee)
        assertEquals(0L, cart.total)
        cart.add(store, tomato)
        cart.clear()
        assertTrue(cart.isEmpty)
        assertEquals(null, cart.store)
    }
}
