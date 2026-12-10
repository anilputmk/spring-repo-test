package com.example.test.demo.order.repository

import com.example.test.demo.order.entity.Order
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase
import org.springframework.data.repository.findByIdOrNull
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class OrderRepositoryTest {
	@Autowired
	lateinit var orderRepository: OrderRepository

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:h2:mem:orders_repo;MODE=PostgreSQL;DB_CLOSE_DELAY=-1" }
			registry.add("spring.datasource.username") { "sa" }
			registry.add("spring.datasource.password") { "" }
			registry.add("spring.datasource.driver-class-name") { "org.h2.Driver" }
			registry.add("spring.flyway.locations") { "classpath:db/migration" }
			registry.add("spring.sql.init.mode") { "never" }
		}
	}

	@Test
	fun `saves and finds order by id`() {
		val createdAt = Instant.parse("2026-03-01T12:00:00Z")
		val saved = orderRepository.saveAndFlush(
			Order(
				customerCode = "CUST-77",
				status = "PAID",
				totalCents = 9900,
				createdAt = createdAt,
			),
		)

		val found = orderRepository.findByIdOrNull(requireNotNull(saved.id))
		assertNotNull(found)
		assertEquals("CUST-77", found.customerCode)
		assertEquals("PAID", found.status)
		assertEquals(9900, found.totalCents)
		assertEquals(createdAt, found.createdAt)
	}

	@Test
	fun `returns null when order does not exist`() {
		assertNull(orderRepository.findByIdOrNull(999_999L))
	}
}
