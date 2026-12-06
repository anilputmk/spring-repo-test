package com.example.test.demo.order

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/orders")
class OrderController(
	private val orderService: OrderService,
) {
	@GetMapping("/{id}")
	fun get(@PathVariable id: Long): OrderResponse = orderService.findById(id)

	/**
	 * Red-herring path: unindexed LIKE over order_events.
	 * Not hit by load/orders-lookup.py — useful during diagnosis only.
	 */
	@GetMapping("/reports/search")
	fun slowSearch(
		@RequestParam(defaultValue = "event-1") needle: String,
	): SlowReportResponse = orderService.slowReport(needle)
}
