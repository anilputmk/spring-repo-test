package com.example.test.demo.order.model

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderResponseTest {
	@Test
	fun `maps order fields to response`() {
		val order = Order(
			id = 42,
			customerCode = "CUST-1",
			status = "PAID",
			totalCents = 2500,
			createdAt = Instant.parse("2024-01-01T00:00:00Z"),
		)

		val response = OrderResponse.from(order)

		assertEquals(42, response.id)
		assertEquals("CUST-1", response.customerCode)
		assertEquals("PAID", response.status)
		assertEquals(2500, response.totalCents)
	}
}
