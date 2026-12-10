package com.example.test.demo

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import kotlin.test.assertEquals

/**
 * Context loads against H2 with Flyway V1 schema migration so unit CI stays green without Docker.
 * The p99 regression only appears under the Postgres + k6/python load profile.
 */
@SpringBootTest
class DemoApplicationTests {
	@Autowired
	lateinit var jdbcClient: JdbcClient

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

	@Test
	fun contextLoadsAndFlywayAppliesV1Schema() {
		val appliedV1 = jdbcClient
			.sql("SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" = '1' AND \"success\" = TRUE")
			.query(Long::class.java)
			.single()
		assertEquals(1L, appliedV1)
	}
}
