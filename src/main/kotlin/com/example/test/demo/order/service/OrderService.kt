package com.example.test.demo.order.service

import com.example.test.demo.order.model.OrderResponse
import com.example.test.demo.order.model.SlowReportResponse
import com.example.test.demo.order.repository.OrderRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException

@Service
class OrderService(
	private val orderRepository: OrderRepository,
) {
	fun findById(id: Long): OrderResponse {
		val order = orderRepository.findById(id)
			?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "order $id not found")
		return OrderResponse.from(order)
	}

	fun slowReport(needle: String): SlowReportResponse {
		val row = orderRepository.countEventsMatching(needle)
		return SlowReportResponse(
			matchingEvents = row.matchingEvents,
			sampleOrderIds = row.sampleOrderIds,
			elapsedMs = row.elapsedMs,
		)
	}
}
