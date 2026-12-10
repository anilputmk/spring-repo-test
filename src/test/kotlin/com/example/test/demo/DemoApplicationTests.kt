package com.example.test.demo

import com.example.test.demo.order.entity.Order
import com.example.test.demo.order.entity.OrderEvent
import com.example.test.demo.order.repository.OrderEventRepository
import com.example.test.demo.order.repository.OrderRepository
import io.micrometer.core.instrument.MeterRegistry
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.Instant
import kotlin.test.assertEquals

/**
 * Full SpringBootTest against H2 + Flyway V1 schema so unit CI stays green without Docker.
 * The p99 regression only appears under the Postgres + k6/python load profile.
 */
@SpringBootTest
@AutoConfigureMockMvc
class DemoApplicationTests {
	@Autowired
	lateinit var mockMvc: MockMvc

	@Autowired
	lateinit var jdbcClient: JdbcClient

	@Autowired
	lateinit var orderRepository: OrderRepository

	@Autowired
	lateinit var orderEventRepository: OrderEventRepository

	@Autowired
	lateinit var meterRegistry: MeterRegistry

	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:h2:mem:orders;MODE=PostgreSQL;DB_CLOSE_DELAY=-1" }
			registry.add("spring.datasource.username") { "sa" }
			registry.add("spring.datasource.password") { "" }
			registry.add("spring.datasource.driver-class-name") { "org.h2.Driver" }
			registry.add("spring.flyway.locations") { "classpath:db/migration" }
			registry.add("spring.sql.init.mode") { "never" }
			registry.add("spring.datasource.hikari.maximum-pool-size") { "5" }
			registry.add("spring.datasource.hikari.connection-timeout") { "5000" }
		}
	}

	@BeforeEach
	fun cleanDatabase() {
		orderEventRepository.deleteAll()
		orderRepository.deleteAll()
	}

	@Test
	fun contextLoadsAndFlywayAppliesV1Schema() {
		val appliedV1 = jdbcClient
			.sql("SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" = '1' AND \"success\" = TRUE")
			.query(Long::class.java)
			.single()
		assertEquals(1L, appliedV1)
	}

	@Test
	fun `get order returns 200 payload and increments lookup attempts metric`() {
		val createdAt = Instant.parse("2026-04-01T08:15:00Z")
		val saved = orderRepository.saveAndFlush(
			Order(
				customerCode = "CUST-10",
				status = "PAID",
				totalCents = 5500,
				createdAt = createdAt,
			),
		)
		val orderId = requireNotNull(saved.id)
		val beforeCount = meterRegistry.counter("orders.lookup.attempts").count()

		mockMvc.get("/orders/$orderId")
			.andExpect {
				status { isOk() }
				jsonPath("$.id") { value(orderId) }
				jsonPath("$.customerCode") { value("CUST-10") }
				jsonPath("$.status") { value("PAID") }
				jsonPath("$.totalCents") { value(5500) }
				jsonPath("$.createdAt") { value(createdAt.toString()) }
			}

		assertEquals(beforeCount + 1.0, meterRegistry.counter("orders.lookup.attempts").count())
	}

	@Test
	fun `get missing order returns 404`() {
		mockMvc.get("/orders/999999")
			.andExpect {
				status { isNotFound() }
			}
	}

	@Test
	fun `slow report search returns matching count and sample order IDs`() {
		val baseTime = Instant.parse("2026-04-02T00:00:00Z")
		val firstOrder = orderRepository.saveAndFlush(
			Order(customerCode = "CUST-1", status = "PAID", totalCents = 1000, createdAt = baseTime),
		)
		val secondOrder = orderRepository.saveAndFlush(
			Order(customerCode = "CUST-2", status = "PAID", totalCents = 2000, createdAt = baseTime),
		)
		orderEventRepository.saveAndFlush(
			OrderEvent(
				order = firstOrder,
				eventType = "NOTE",
				payload = "payload-event-1",
				createdAt = baseTime.plusSeconds(10),
			),
		)
		orderEventRepository.saveAndFlush(
			OrderEvent(
				order = secondOrder,
				eventType = "SHIPPED",
				payload = "payload-event-1",
				createdAt = baseTime.plusSeconds(20),
			),
		)

		mockMvc.get("/orders/reports/search") {
			param("needle", "event-1")
		}.andExpect {
			status { isOk() }
			jsonPath("$.matchingEvents") { value(2) }
			jsonPath("$.sampleOrderIds[0]") { value(requireNotNull(secondOrder.id)) }
			jsonPath("$.sampleOrderIds[1]") { value(requireNotNull(firstOrder.id)) }
			jsonPath("$.elapsedMs") { isNumber() }
		}
	}
}
