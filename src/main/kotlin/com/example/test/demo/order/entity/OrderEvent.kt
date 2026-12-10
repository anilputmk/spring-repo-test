package com.example.test.demo.order.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant

@Entity
@Table(name = "order_events")
class OrderEvent(
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	val id: Long? = null,

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	val order: Order,

	@Column(name = "event_type", nullable = false, length = 64)
	val eventType: String,

	@Column(name = "payload", nullable = false, columnDefinition = "TEXT")
	val payload: String,

	@Column(name = "created_at", nullable = false)
	val createdAt: Instant = Instant.now(),
)
