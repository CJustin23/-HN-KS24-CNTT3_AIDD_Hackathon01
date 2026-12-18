package com.laundrygo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.RescheduleLog;
import com.laundrygo.model.ServiceCode;
import com.laundrygo.model.ServiceType;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.RescheduleLogRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class OrderServiceTest {
  private LaundryOrderRepository orderRepository;
  private CustomerRepository customerRepository;
  private ServiceTypeRepository serviceTypeRepository;
  private RescheduleLogRepository rescheduleLogRepository;
  private OrderService orderService;

  @BeforeEach
  void setUp() {
    orderRepository = mock(LaundryOrderRepository.class);
    customerRepository = mock(CustomerRepository.class);
    serviceTypeRepository = mock(ServiceTypeRepository.class);
    rescheduleLogRepository = mock(RescheduleLogRepository.class);
    orderService = new OrderService(
        orderRepository,
        customerRepository,
        serviceTypeRepository,
        rescheduleLogRepository,
        "2026-12-22");
  }

  private LaundryOrder buildOrder(
      Long id, ServiceCode code, int price, int capacity, int weightKg, LocalDate washDate, OrderStatus status) {
    Customer customer = new Customer();
    customer.setId(1L);
    customer.setName("Test Customer");
    customer.setPoints(10);

    ServiceType serviceType = new ServiceType();
    serviceType.setId((long) (code.ordinal() + 1));
    serviceType.setCode(code);
    serviceType.setName(code.name());
    serviceType.setPricePerKg(price);
    serviceType.setDailyCapacityKg(capacity);

    LaundryOrder order = new LaundryOrder();
    order.setId(id);
    order.setCustomer(customer);
    order.setServiceType(serviceType);
    order.setWeightKg(weightKg);
    order.setWashDate(washDate);
    order.setWashFee(weightKg * price);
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
    LaundryOrder o1 = buildOrder(1L, ServiceCode.WASH_FOLD, 20000, 30, 5, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    LaundryOrder o2 = buildOrder(2L, ServiceCode.DRY_CLEAN, 45000, 12, 3, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    LaundryOrder o3 = buildOrder(3L, ServiceCode.WASH_FOLD, 20000, 30, 6, LocalDate.of(2026, 12, 22), OrderStatus.READY);
    when(orderRepository.findAllByOrderByIdAsc()).thenReturn(List.of(o1, o2, o3));

    List<LaundryOrder> filtered = orderService.listOrders("RECEIVED", "WASH_FOLD", "2026-12-22");
    assertEquals(1, filtered.size());
    assertEquals(1L, filtered.get(0).getId());
  }

  @Test
  void markReadySucceedsWhenWashDateReachedAndBlocksFutureOrWrongStatus() {
    LaundryOrder pastDue = buildOrder(3L, ServiceCode.WASH_FOLD, 20000, 30, 6, LocalDate.of(2026, 12, 21), OrderStatus.RECEIVED);
    when(orderRepository.findById(3L)).thenReturn(Optional.of(pastDue));
    when(orderRepository.save(any(LaundryOrder.class))).thenAnswer(inv -> inv.getArgument(0));

    LaundryOrder ready = orderService.markReady(3L);
    assertEquals(OrderStatus.READY, ready.getStatus());
    assertEquals(LocalDate.of(2026, 12, 24), ready.getPickupDeadline());

    LaundryOrder futureOrder = buildOrder(2L, ServiceCode.DRY_CLEAN, 45000, 12, 3, LocalDate.of(2026, 12, 24), OrderStatus.RECEIVED);
    when(orderRepository.findById(2L)).thenReturn(Optional.of(futureOrder));
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> orderService.markReady(2L)).getStatus());

    LaundryOrder alreadyReady = buildOrder(12L, ServiceCode.WASH_FOLD, 20000, 30, 7, LocalDate.of(2026, 12, 20), OrderStatus.READY);
    when(orderRepository.findById(12L)).thenReturn(Optional.of(alreadyReady));
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> orderService.markReady(12L)).getStatus());

    when(orderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> orderService.markReady(999L)).getStatus());
  }

  @Test
  void calculateHoldingFeeMatchesSpecForAllDays() {
    assertEquals(0, orderService.calculateHoldingFee(0));
    assertEquals(6000, orderService.calculateHoldingFee(1));
    assertEquals(15000, orderService.calculateHoldingFee(2));
    assertEquals(24000, orderService.calculateHoldingFee(3));
    assertEquals(33000, orderService.calculateHoldingFee(4));
    assertEquals(42000, orderService.calculateHoldingFee(5));
  }

  @Test
  void rescheduleOrderCalculatesFeesAndPersistsLog() {
    LaundryOrder order = buildOrder(5L, ServiceCode.WASH_FOLD, 20000, 30, 4, LocalDate.of(2026, 12, 25), OrderStatus.RECEIVED);
    when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
    when(orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(1L, LocalDate.of(2026, 12, 28), OrderStatus.CANCELLED))
        .thenReturn(List.of());
    when(orderRepository.save(any(LaundryOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.save(any(RescheduleLog.class))).thenAnswer(inv -> inv.getArgument(0));
    when(rescheduleLogRepository.findByOrderIdOrderByIdAsc(5L)).thenReturn(List.of(new RescheduleLog()));

    Map<String, Object> result = orderService.rescheduleOrder(5L, "2026-12-28");
    assertEquals(24000, result.get("fee"));
    assertEquals(LocalDate.of(2026, 12, 28), order.getWashDate());
    assertEquals(1, order.getRescheduleCount());
    assertEquals(24000, order.getRescheduleFee());
    verify(rescheduleLogRepository).save(any(RescheduleLog.class));
  }

  @Test
  void rescheduleOrderValidatesCapacityLimitsStatusAndDates() {
    LaundryOrder order5 = buildOrder(5L, ServiceCode.WASH_FOLD, 20000, 30, 4, LocalDate.of(2026, 12, 25), OrderStatus.RECEIVED);
    LaundryOrder existing8 = buildOrder(8L, ServiceCode.WASH_FOLD, 20000, 30, 12, LocalDate.of(2026, 12, 27), OrderStatus.RECEIVED);
    LaundryOrder existing9 = buildOrder(9L, ServiceCode.WASH_FOLD, 20000, 30, 15, LocalDate.of(2026, 12, 27), OrderStatus.RECEIVED);
    when(orderRepository.findById(5L)).thenReturn(Optional.of(order5));
    when(orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(1L, LocalDate.of(2026, 12, 27), OrderStatus.CANCELLED))
        .thenReturn(List.of(existing8, existing9));

    ApiException capEx = assertThrows(ApiException.class, () -> orderService.rescheduleOrder(5L, "2026-12-27"));
    assertEquals(HttpStatus.CONFLICT, capEx.getStatus());
    assertEquals(LocalDate.of(2026, 12, 25), order5.getWashDate());

    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(5L, "2026-12-25")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(5L, "2026-12-31")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(5L, "2026-02-30")).getStatus());

    LaundryOrder order1Today = buildOrder(1L, ServiceCode.WASH_FOLD, 20000, 30, 5, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    when(orderRepository.findById(1L)).thenReturn(Optional.of(order1Today));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(1L, "2026-12-24")).getStatus());

    LaundryOrder order6Maxed = buildOrder(6L, ServiceCode.DRY_CLEAN, 45000, 12, 2, LocalDate.of(2026, 12, 27), OrderStatus.RECEIVED);
    order6Maxed.setRescheduleCount(2);
    when(orderRepository.findById(6L)).thenReturn(Optional.of(order6Maxed));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(6L, "2026-12-28")).getStatus());

    LaundryOrder cancelled10 = buildOrder(10L, ServiceCode.DRY_CLEAN, 45000, 12, 5, LocalDate.of(2026, 12, 25), OrderStatus.CANCELLED);
    when(orderRepository.findById(10L)).thenReturn(Optional.of(cancelled10));
    assertEquals(HttpStatus.CONFLICT,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(10L, "2026-12-26")).getStatus());

    when(orderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND,
        assertThrows(ApiException.class, () -> orderService.rescheduleOrder(999L, "2026-12-26")).getStatus());
  }
}
