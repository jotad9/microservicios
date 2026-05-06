package com.example.orderservice.infrastructure.adapter.input.rest;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.application.port.input.CreateOrderUseCase;
import com.example.orderservice.application.port.input.GetOrderUseCase;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * ADAPTADOR DRIVING: API REST para pedidos.
 *
 * En Hexagonal Architecture, el controller es un adaptador de ENTRADA.
 * Traduce peticiones HTTP a llamadas a los casos de uso del dominio.
 * NO conoce la implementación, solo las interfaces (puertos).
 *
 * Endpoints:
 *   POST /api/orders          → Crear un nuevo pedido
 *   GET  /api/orders          → Listar todos los pedidos
 *   GET  /api/orders/{id}     → Consultar un pedido por ID
 */
@RestController
@RequestMapping("/api/orders")
public class OrderRestController {

    private final CreateOrderUseCase createOrderUseCase;
    private final GetOrderUseCase getOrderUseCase;

    public OrderRestController(CreateOrderUseCase createOrderUseCase,
                               GetOrderUseCase getOrderUseCase) {
        this.createOrderUseCase = createOrderUseCase;
        this.getOrderUseCase = getOrderUseCase;
    }

    @PostMapping
    public ResponseEntity<Order> createOrder(@RequestBody Map<String, Object> request) {
        String productId = (String) request.get("productId");
        int quantity = (int) request.get("quantity");
        String customerEmail = (String) request.get("customerEmail");

        Order order = createOrderUseCase.createOrder(productId, quantity, customerEmail);
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping
    public ResponseEntity<List<Order>> getAllOrders() {
        return ResponseEntity.ok(getOrderUseCase.findAll());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> getOrderById(@PathVariable String id) {
        return getOrderUseCase.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}


