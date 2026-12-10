package com.example.test.demo.order.repository

import com.example.test.demo.order.entity.Order
import org.springframework.data.jpa.repository.JpaRepository

interface OrderRepository : JpaRepository<Order, Long>
