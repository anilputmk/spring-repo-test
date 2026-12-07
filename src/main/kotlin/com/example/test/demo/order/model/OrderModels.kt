package com.example.test.demo.order.model

import java.time.Instant

data class Order(
	val id: Long,
	val customerCode: String,
	val status: String,
	val totalCents: Long,
	val createdAt: Instant,
)

data class OrderResponse(
	val id: Long,
	val customerCode: String,
	val status: String,
	val totalCents: Long,
	val createdAt: Instant,
) {
	companion object {
		fun from(order: Order) = OrderResponse(
			id = order.id,
			customerCode = order.customerCode,
			status = order.status,
			totalCents = order.totalCents,
			createdAt = order.createdAt,
		)
	}
}

data class SlowReportResponse(
	val matchingEvents: Long,
	val sampleOrderIds: List<Long>,
	val elapsedMs: Long,
)
