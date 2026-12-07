package com.example.test.demo.order.repository

import com.example.test.demo.order.model.Order
import io.micrometer.core.instrument.MeterRegistry
import org.springframework.dao.TransientDataAccessException
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.retry.annotation.Backoff
import org.springframework.retry.annotation.Retryable
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.SQLException
import java.sql.SQLTransientConnectionException

@Repository
class OrderRepository(
	private val jdbcClient: JdbcClient,
	private val meterRegistry: MeterRegistry,
) {
	/**
	 * Inherited retry wrapper around the primary lookup.
	 * Under pool pressure these retries amplify waiters and destroy p99.
	 * (Do not "fix" this during Input-1 preparation — that is the recording task.)
	 */
	@Transactional(readOnly = true)
	@Retryable(
		retryFor = [
			SQLException::class,
			SQLTransientConnectionException::class,
			TransientDataAccessException::class,
			RuntimeException::class,
		],
		maxAttemptsExpression = "\${orders.retry.max-attempts:8}",
		backoff = Backoff(delayExpression = "\${orders.retry.delay-ms:25}"),
	)
	fun findById(id: Long): Order? {
		meterRegistry.counter("orders.lookup.attempts").increment()
		// Hold the transactional pool connection briefly so moderate concurrency
		// contends on Hikari. Combined with aggressive retries this is the load-only p99 failure.
		jdbcClient
			.sql("SELECT (pg_sleep(0.2) IS NULL)")
			.query { rs, _ -> rs.getBoolean(1) }
			.single()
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
