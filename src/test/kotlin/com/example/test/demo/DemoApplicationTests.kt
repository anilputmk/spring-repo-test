package com.example.test.demo

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.jdbc.Sql

/**
 * Context loads against H2 so unit CI stays green without Docker.
 * The p99 regression only appears under the Postgres + k6/python load profile.
 */
@SpringBootTest
@Sql(scripts = ["/schema-h2.sql", "/data-h2.sql"])
class DemoApplicationTests {
	companion object {
		@JvmStatic
		@DynamicPropertySource
		fun props(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:h2:mem:orders;MODE=PostgreSQL;DB_CLOSE_DELAY=-1" }
			registry.add("spring.datasource.username") { "sa" }
			registry.add("spring.datasource.password") { "" }
			registry.add("spring.datasource.driver-class-name") { "org.h2.Driver" }
			registry.add("spring.sql.init.mode") { "never" }
			registry.add("spring.datasource.hikari.maximum-pool-size") { "5" }
			registry.add("spring.datasource.hikari.connection-timeout") { "5000" }
		}
	}

	@Test
	fun contextLoads() {
		// green on a quiet single-thread context — does not catch load-only failure
	}
}
