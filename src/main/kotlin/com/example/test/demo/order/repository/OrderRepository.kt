package com.example.test.demo.order.repository

import com.example.test.demo.order.model.Order
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional

@Repository
class OrderRepository(
	private val jdbcClient: JdbcClient,
	private val meterRegistry: MeterRegistry,
) {
	@Transactional(readOnly = true)
	fun findById(id: Long): Order? {
		meterRegistry.counter("orders.lookup.attempts").increment()
		return jdbcClient
			.sql(
				"""
				SELECT id, customer_code, status, total_cents, created_at
				FROM orders
				WHERE id = :id
				""".trimIndent(),
			)
			.param("id", id)
			.query { rs, _ ->
				Order(
					id = rs.getLong("id"),
					customerCode = rs.getString("customer_code"),
					status = rs.getString("status"),
					totalCents = rs.getLong("total_cents"),
					createdAt = rs.getTimestamp("created_at").toInstant(),
				)
			}
			.optional()
			.orElse(null)
	}

	fun countEventsMatching(needle: String): SlowReportRow {
		val started = System.nanoTime()
		val count = jdbcClient
			.sql(
				"""
				SELECT COUNT(*) AS cnt
				FROM order_events
				WHERE payload LIKE :needle
				""".trimIndent(),
			)
			.param("needle", "%$needle%")
			.query { rs, _ -> rs.getLong("cnt") }
			.single()

		val sample = jdbcClient
			.sql(
				"""
				SELECT order_id
				FROM order_events
				WHERE payload LIKE :needle
				ORDER BY created_at DESC
				LIMIT 5
				""".trimIndent(),
			)
			.param("needle", "%$needle%")
			.query { rs, _ -> rs.getLong("order_id") }
			.list()

		val elapsedMs = (System.nanoTime() - started) / 1_000_000
		return SlowReportRow(count, sample, elapsedMs)
	}
}

data class SlowReportRow(
	val matchingEvents: Long,
	val sampleOrderIds: List<Long>,
	val elapsedMs: Long,
)
