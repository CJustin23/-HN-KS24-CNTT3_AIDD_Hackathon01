package com.laundrygo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.ServiceCode;
import com.laundrygo.model.ServiceType;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class OrderServiceTest {
  private LaundryOrderRepository orderRepository;
  private CustomerRepository customerRepository;
  private ServiceTypeRepository serviceTypeRepository;
  private OrderService orderService;

  @BeforeEach
  void setUp() {
    orderRepository = mock(LaundryOrderRepository.class);
    customerRepository = mock(CustomerRepository.class);
    serviceTypeRepository = mock(ServiceTypeRepository.class);
    orderService = new OrderService(orderRepository, customerRepository, serviceTypeRepository, "2026-12-22");
  }

  private LaundryOrder buildOrder(Long id, ServiceCode code, LocalDate washDate, OrderStatus status) {
    Customer customer = new Customer();
    customer.setId(1L);
    customer.setName("Test Customer");
    customer.setPoints(10);

    ServiceType serviceType = new ServiceType();
    serviceType.setId(1L);
    serviceType.setCode(code);
    serviceType.setName(code.name());
    serviceType.setPricePerKg(20000);
    serviceType.setDailyCapacityKg(30);

    LaundryOrder order = new LaundryOrder();
    order.setId(id);
    order.setCustomer(customer);
    order.setServiceType(serviceType);
    order.setWeightKg(5);
    order.setWashDate(washDate);
    order.setWashFee(100000);
    order.setStatus(status);
    return order;
  }

  @Test
  void listOrdersRejectsInvalidStatusAndDateAndServiceTypeWith400() {
    ApiException badStatus = assertThrows(ApiException.class,
        () -> orderService.listOrders("DONE", null, null));
    assertEquals(HttpStatus.BAD_REQUEST, badStatus.getStatus());

    ApiException badDate = assertThrows(ApiException.class,
        () -> orderService.listOrders(null, null, "2026-13-01"));
    assertEquals(HttpStatus.BAD_REQUEST, badDate.getStatus());

    ApiException badService = assertThrows(ApiException.class,
        () -> orderService.listOrders(null, "EXPRESS", null));
    assertEquals(HttpStatus.BAD_REQUEST, badService.getStatus());
  }

  @Test
  void listOrdersCombinesStatusServiceTypeAndWashDate() {
    LaundryOrder o1 = buildOrder(1L, ServiceCode.WASH_FOLD, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    LaundryOrder o2 = buildOrder(2L, ServiceCode.DRY_CLEAN, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    LaundryOrder o3 = buildOrder(3L, ServiceCode.WASH_FOLD, LocalDate.of(2026, 12, 22), OrderStatus.READY);
    when(orderRepository.findAllByOrderByIdAsc()).thenReturn(List.of(o1, o2, o3));

    List<LaundryOrder> filtered = orderService.listOrders("RECEIVED", "WASH_FOLD", "2026-12-22");
    assertEquals(1, filtered.size());
    assertEquals(1L, filtered.get(0).getId());
  }

  @Test
  void markReadySucceedsWhenWashDateReachedAndBlocksFutureOrWrongStatus() {
    LaundryOrder pastDue = buildOrder(3L, ServiceCode.WASH_FOLD, LocalDate.of(2026, 12, 21), OrderStatus.RECEIVED);
    when(orderRepository.findById(3L)).thenReturn(Optional.of(pastDue));
    when(orderRepository.save(any(LaundryOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    LaundryOrder ready = orderService.markReady(3L);
    assertEquals(OrderStatus.READY, ready.getStatus());
    assertEquals(LocalDate.of(2026, 12, 24), ready.getPickupDeadline());

    LaundryOrder futureOrder = buildOrder(2L, ServiceCode.DRY_CLEAN, LocalDate.of(2026, 12, 24), OrderStatus.RECEIVED);
    when(orderRepository.findById(2L)).thenReturn(Optional.of(futureOrder));
    ApiException futureEx = assertThrows(ApiException.class, () -> orderService.markReady(2L));
    assertEquals(HttpStatus.CONFLICT, futureEx.getStatus());

    LaundryOrder alreadyReady = buildOrder(12L, ServiceCode.WASH_FOLD, LocalDate.of(2026, 12, 20), OrderStatus.READY);
    when(orderRepository.findById(12L)).thenReturn(Optional.of(alreadyReady));
    ApiException statusEx = assertThrows(ApiException.class, () -> orderService.markReady(12L));
    assertEquals(HttpStatus.CONFLICT, statusEx.getStatus());

    when(orderRepository.findById(999L)).thenReturn(Optional.empty());
    ApiException notFound = assertThrows(ApiException.class, () -> orderService.markReady(999L));
    assertEquals(HttpStatus.NOT_FOUND, notFound.getStatus());
  }
}
