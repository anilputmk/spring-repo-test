package com.example.test.demo.order.entity

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class OrderEntityMappingTest {
	@Autowired
	lateinit var entityManager: TestEntityManager

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:h2:mem:orders_jpa_mapping;MODE=PostgreSQL;DB_CLOSE_DELAY=-1" }
			registry.add("spring.datasource.username") { "sa" }
			registry.add("spring.datasource.password") { "" }
			registry.add("spring.datasource.driver-class-name") { "org.h2.Driver" }
			registry.add("spring.flyway.locations") { "classpath:db/migration" }
			registry.add("spring.sql.init.mode") { "never" }
		}
	}

	@Test
	fun `persists and reloads order and order event validated against Flyway V1`() {
		val createdAt = Instant.parse("2026-01-15T10:30:00Z")
		val savedOrder = entityManager.persistAndFlush(
			Order(
				customerCode = "CUST-99",
				status = "PAID",
				totalCents = 4200,
				createdAt = createdAt,
			),
		)

		val savedEvent = entityManager.persistAndFlush(
			OrderEvent(
				order = savedOrder,
				eventType = "SHIPPED",
				payload = "tracking-event-1",
				createdAt = createdAt,
			),
		)

		entityManager.clear()

		val eventId = requireNotNull(savedEvent.id)
		val reloadedEvent = entityManager.find(OrderEvent::class.java, eventId)
		assertNotNull(reloadedEvent)
		assertEquals("SHIPPED", reloadedEvent.eventType)
		assertEquals("tracking-event-1", reloadedEvent.payload)
		assertEquals(savedOrder.id, reloadedEvent.order.id)
		assertEquals("CUST-99", reloadedEvent.order.customerCode)
	}
}
