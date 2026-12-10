package com.example.test.demo.order.model

import com.example.test.demo.order.entity.Order
import java.time.Instant

data class OrderResponse(
	val id: Long,
	val customerCode: String,
	val status: String,
	val totalCents: Long,
	val createdAt: Instant,
) {
	companion object {
		fun from(order: Order) = OrderResponse(
			id = requireNotNull(order.id) { "Persisted Order must have a non-null id" },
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
