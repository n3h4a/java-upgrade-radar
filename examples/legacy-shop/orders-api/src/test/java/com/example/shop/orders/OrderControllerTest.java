package com.example.shop.orders;

import static org.mockito.Matchers.anyLong;
import static org.mockito.Mockito.when;
import static org.junit.Assert.assertEquals;

import java.util.Optional;

import com.example.shop.orders.domain.OrderRepository;
import com.example.shop.orders.web.OrderController;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.web.client.RestTemplate;

@RunWith(MockitoJUnitRunner.class)
public class OrderControllerTest {

    @Mock
    private OrderRepository orders;

    @Mock
    private RestTemplate payments;

    @Test
    public void unknownOrderIsNotFound() {
        when(orders.findById(anyLong())).thenReturn(Optional.empty());
        OrderController controller = new OrderController(orders, payments);
        assertEquals(404, controller.get(42L).getStatusCodeValue());
    }

    @Test
    public void controllerIsCreated() {
        assertEquals(OrderController.class, new OrderController(orders, payments).getClass());
    }
}
