package com.example.test.demo.order.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "orders")
class Order(
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	val id: Long? = null,

	@Column(name = "customer_code", nullable = false, length = 64)
	val customerCode: String,

	@Column(name = "status", nullable = false, length = 32)
	val status: String,

	@Column(name = "total_cents", nullable = false)
	val totalCents: Long,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant = Instant.now(),
)
