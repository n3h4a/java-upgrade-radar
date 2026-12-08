package com.example.shop.orders.web;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

import com.example.shop.orders.domain.Order;
import com.example.shop.orders.domain.OrderRepository;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

@RestController
@RequestMapping("/orders")
@Api(tags = "orders")
public class OrderController {

    private final OrderRepository orders;
    private final RestTemplate payments;

    public OrderController(OrderRepository orders, RestTemplate payments) {
        this.orders = orders;
        this.payments = payments;
    }

    @ApiOperation("Find an order")
    @GetMapping("/{id}")
    public ResponseEntity<Order> get(@PathVariable Long id) {
        return orders.findById(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @ApiOperation("Place an order")
    @PostMapping
    public Order place(@Valid @RequestBody Order order, HttpServletRequest request) {
        ResponseEntity<String> auth = payments.postForEntity("http://payments/authorise", order, String.class);
        HttpStatus status = auth.getStatusCode();
        if (status != HttpStatus.OK) {
            order.setStatus("PAYMENT_PENDING");
        }
        return orders.save(order);
    }
}
