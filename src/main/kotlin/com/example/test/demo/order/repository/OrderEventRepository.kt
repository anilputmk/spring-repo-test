package com.example.test.demo.order.repository

import com.example.test.demo.order.entity.OrderEvent
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param

interface OrderEventRepository : JpaRepository<OrderEvent, Long> {
	fun countByPayloadContaining(needle: String): Long

	@Query(
		"""
		SELECT e.order.id
		FROM OrderEvent e
		WHERE e.payload LIKE CONCAT('%', :needle, '%')
		ORDER BY e.createdAt DESC
		""",
	)
	fun findSampleOrderIdsByPayloadContaining(
		@Param("needle") needle: String,
		pageable: Pageable,
	): List<Long>
}
