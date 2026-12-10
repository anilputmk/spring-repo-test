package com.example.test.demo.order.repository

import com.example.test.demo.order.entity.Order
import com.example.test.demo.order.entity.OrderEvent
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.data.domain.PageRequest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import kotlin.test.assertEquals

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class OrderEventRepositoryTest {
	@Autowired
	lateinit var entityManager: TestEntityManager

	@Autowired
	lateinit var orderEventRepository: OrderEventRepository

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:h2:mem:orders_event_repo;MODE=PostgreSQL;DB_CLOSE_DELAY=-1" }
			registry.add("spring.datasource.username") { "sa" }
			registry.add("spring.datasource.password") { "" }
			registry.add("spring.datasource.driver-class-name") { "org.h2.Driver" }
			registry.add("spring.flyway.locations") { "classpath:db/migration" }
			registry.add("spring.sql.init.mode") { "never" }
		}
	}

	@Test
	fun `counts matching events and returns top 5 newest order IDs`() {
		val baseTime = Instant.parse("2026-02-01T00:00:00Z")
		val savedOrderIds = (1..6).map { index ->
			val order = entityManager.persistAndFlush(
				Order(
					customerCode = "CUST-$index",
					status = "PAID",
					totalCents = index * 1000L,
					createdAt = baseTime,
				),
			)
			entityManager.persistAndFlush(
				OrderEvent(
					order = order,
					eventType = "AUDIT",
					payload = "prefix-needle-match-$index",
					createdAt = baseTime.plusSeconds(index.toLong() * 60),
				),
			)
			requireNotNull(order.id)
		}

		// Non-matching event should be excluded from count and sample
		val unrelatedOrder = requireNotNull(entityManager.find(Order::class.java, savedOrderIds.first()))
		entityManager.persistAndFlush(
			OrderEvent(
				order = unrelatedOrder,
				eventType = "NOTE",
				payload = "unrelated-payload",
				createdAt = baseTime.plusSeconds(9999),
			),
		)
		entityManager.clear()

		val count = orderEventRepository.countByPayloadContaining("needle-match")
		val sampleOrderIds = orderEventRepository.findSampleOrderIdsByPayloadContaining(
			needle = "needle-match",
			pageable = PageRequest.of(0, 5),
		)

		assertEquals(6L, count)
		assertEquals(savedOrderIds.reversed().take(5), sampleOrderIds)
	}

	@Test
	fun `returns zero count and empty list when no events match`() {
		assertEquals(0L, orderEventRepository.countByPayloadContaining("does-not-exist"))
		assertEquals(
			emptyList(),
			orderEventRepository.findSampleOrderIdsByPayloadContaining("does-not-exist", PageRequest.of(0, 5)),
		)
	}
}
