package com.example.test.demo.order.service

import com.example.test.demo.order.model.OrderResponse
import com.example.test.demo.order.model.SlowReportResponse
import com.example.test.demo.order.repository.OrderEventRepository
import com.example.test.demo.order.repository.OrderRepository
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.data.domain.PageRequest
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

@Service
class OrderService(
	private val orderRepository: OrderRepository,
	private val orderEventRepository: OrderEventRepository,
	private val meterRegistry: MeterRegistry,
) {
	@Transactional(readOnly = true)
	fun findById(id: Long): OrderResponse {
		meterRegistry.counter("orders.lookup.attempts").increment()
		val order = orderRepository.findByIdOrNull(id)
			?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "order $id not found")
		return OrderResponse.from(order)
	}

	@Transactional(readOnly = true)
	fun slowReport(needle: String): SlowReportResponse {
		val started = System.nanoTime()
		val count = orderEventRepository.countByPayloadContaining(needle)
		val sampleOrderIds = orderEventRepository.findSampleOrderIdsByPayloadContaining(
			needle = needle,
			pageable = PageRequest.of(0, 5),
		)
		val elapsedMs = (System.nanoTime() - started) / 1_000_000
		return SlowReportResponse(
			matchingEvents = count,
			sampleOrderIds = sampleOrderIds,
			elapsedMs = elapsedMs,
		)
	}
}
