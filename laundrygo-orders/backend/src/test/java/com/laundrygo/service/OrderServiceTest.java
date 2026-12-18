package com.laundrygo.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.laundrygo.dto.CustomerReportRow;
import com.laundrygo.dto.PickupOrderRequest;
import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.PaymentMethod;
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

  private Customer buildCustomer(Long id, String name, int points) {
    Customer customer = new Customer();
    customer.setId(id);
    customer.setName(name);
    customer.setPoints(points);
    return customer;
  }

  private LaundryOrder buildOrder(
      Long id, Customer customer, ServiceCode code, int price, int capacity, int weightKg, LocalDate washDate, OrderStatus status) {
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

  private LaundryOrder buildOrder(
      Long id, ServiceCode code, int price, int capacity, int weightKg, LocalDate washDate, OrderStatus status) {
    return buildOrder(id, buildCustomer(1L, "Test Customer", 10), code, price, capacity, weightKg, washDate, status);
  }

  @Test
  void listOrdersRejectsInvalidStatusAndDateAndServiceTypeWith400() {
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.listOrders("DONE", null, null)).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.listOrders(null, null, "2026-13-01")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.listOrders(null, "EXPRESS", null)).getStatus());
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

  @Test
  void pickupOrderHandlesOnTimeLateCappedAndValidation() {
    when(orderRepository.save(any(LaundryOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

    // On deadline (0 late days) -> 0 storage fee, points earned and added to customer
    Customer c6 = buildCustomer(6L, "Dang Gia Bao", 60);
    LaundryOrder order12 = buildOrder(12L, c6, ServiceCode.WASH_FOLD, 20000, 30, 7, LocalDate.of(2026, 12, 20), OrderStatus.READY);
    order12.setPickupDeadline(LocalDate.of(2026, 12, 22));
    when(orderRepository.findById(12L)).thenReturn(Optional.of(order12));

    PickupOrderRequest cashReq = new PickupOrderRequest();
    cashReq.setPaymentMethod("CASH");
    Map<String, Object> onTimeRes = orderService.pickupOrder(12L, cashReq);
    assertEquals(OrderStatus.PICKED_UP, order12.getStatus());
    assertEquals(0, order12.getStorageFee());
    assertEquals(14, order12.getPointsEarned());
    assertEquals(74, c6.getPoints());
    assertEquals(PaymentMethod.CASH, order12.getPaymentMethod());
    assertEquals(LocalDate.of(2026, 12, 22), order12.getPickedUpDate());
    assertEquals(140000, onTimeRes.get("payableAmount"));

    // Post-PICKED_UP cannot markReady or reschedule
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> orderService.markReady(12L)).getStatus());
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> orderService.rescheduleOrder(12L, "2026-12-23")).getStatus());

    // 1 day late -> 6,000 storage fee, 0 points
    Customer c2 = buildCustomer(2L, "Tran Van Hung", 12);
    LaundryOrder oneDayLate = buildOrder(100L, c2, ServiceCode.DRY_CLEAN, 45000, 12, 3, LocalDate.of(2026, 12, 19), OrderStatus.READY);
    oneDayLate.setPickupDeadline(LocalDate.of(2026, 12, 21));
    when(orderRepository.findById(100L)).thenReturn(Optional.of(oneDayLate));
    orderService.pickupOrder(100L, cashReq);
    assertEquals(6000, oneDayLate.getStorageFee());
    assertEquals(0, oneDayLate.getPointsEarned());
    assertEquals(12, c2.getPoints());

    // 7 days late capped at washFee (order #15: washFee 40,000, raw 60,000 -> capped 40,000)
    Customer c3 = buildCustomer(3L, "Le Minh Chau", 0);
    LaundryOrder order15 = buildOrder(15L, c3, ServiceCode.WASH_FOLD, 20000, 30, 2, LocalDate.of(2026, 12, 13), OrderStatus.READY);
    order15.setPickupDeadline(LocalDate.of(2026, 12, 15));
    when(orderRepository.findById(15L)).thenReturn(Optional.of(order15));
    orderService.pickupOrder(15L, cashReq);
    assertEquals(40000, order15.getStorageFee());
    assertEquals(0, order15.getPointsEarned());

    // Validation errors: missing/invalid paymentMethod -> 400, non-READY -> 409, missing -> 404
    LaundryOrder readyOrder = buildOrder(14L, c2, ServiceCode.BEDDING, 30000, 20, 6, LocalDate.of(2026, 12, 16), OrderStatus.READY);
    readyOrder.setPickupDeadline(LocalDate.of(2026, 12, 18));
    when(orderRepository.findById(14L)).thenReturn(Optional.of(readyOrder));
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> orderService.pickupOrder(14L, null)).getStatus());
    PickupOrderRequest badPay = new PickupOrderRequest();
    badPay.setPaymentMethod("BANK_TRANSFER");
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> orderService.pickupOrder(14L, badPay)).getStatus());

    LaundryOrder receivedOrder = buildOrder(1L, c2, ServiceCode.WASH_FOLD, 20000, 30, 5, LocalDate.of(2026, 12, 22), OrderStatus.RECEIVED);
    when(orderRepository.findById(1L)).thenReturn(Optional.of(receivedOrder));
    assertEquals(HttpStatus.CONFLICT, assertThrows(ApiException.class, () -> orderService.pickupOrder(1L, cashReq)).getStatus());

    when(orderRepository.findById(999L)).thenReturn(Optional.empty());
    assertEquals(HttpStatus.NOT_FOUND, assertThrows(ApiException.class, () -> orderService.pickupOrder(999L, cashReq)).getStatus());
  }

  @Test
  void pickupOrderAppliesPartialLossBusinessRule() {
    when(orderRepository.save(any(LaundryOrder.class))).thenAnswer(inv -> inv.getArgument(0));
    when(customerRepository.save(any(Customer.class))).thenAnswer(inv -> inv.getArgument(0));

    // Late order #13 with 1 kg lost -> storage fee waived (0), compensation 90,000, payable 45,000, 0 points
    Customer c1 = buildCustomer(1L, "Nguyen Thi Lan", 40);
    LaundryOrder order13 = buildOrder(13L, c1, ServiceCode.DRY_CLEAN, 45000, 12, 3, LocalDate.of(2026, 12, 18), OrderStatus.READY);
    order13.setPickupDeadline(LocalDate.of(2026, 12, 20));
    when(orderRepository.findById(13L)).thenReturn(Optional.of(order13));

    PickupOrderRequest req = new PickupOrderRequest();
    req.setPaymentMethod("CARD");
    req.setLostWeightKg(1);
    Map<String, Object> result = orderService.pickupOrder(13L, req);
    assertEquals(0, order13.getStorageFee());
    assertEquals(1, order13.getLostWeightKg());
    assertEquals(90000, order13.getCompensationAmount());
    assertEquals(0, order13.getPointsEarned());
    assertEquals(40, c1.getPoints());
    assertEquals(45000, result.get("payableAmount"));

    // On-time partial loss earns points on remaining items
    Customer c6 = buildCustomer(6L, "Dang Gia Bao", 60);
    LaundryOrder order12 = buildOrder(12L, c6, ServiceCode.WASH_FOLD, 20000, 30, 7, LocalDate.of(2026, 12, 20), OrderStatus.READY);
    order12.setPickupDeadline(LocalDate.of(2026, 12, 22));
    when(orderRepository.findById(12L)).thenReturn(Optional.of(order12));
    PickupOrderRequest req2 = new PickupOrderRequest();
    req2.setPaymentMethod("CASH");
    req2.setLostWeightKg(2);
    orderService.pickupOrder(12L, req2);
    assertEquals(0, order12.getStorageFee());
    assertEquals(80000, order12.getCompensationAmount());
    assertEquals(10, order12.getPointsEarned()); // (7 - 2) * 20000 / 10000 = 10
    assertEquals(70, c6.getPoints());

    // lostWeightKg >= weightKg rejected with 400
    LaundryOrder order14 = buildOrder(14L, c1, ServiceCode.BEDDING, 30000, 20, 6, LocalDate.of(2026, 12, 16), OrderStatus.READY);
    order14.setPickupDeadline(LocalDate.of(2026, 12, 18));
    when(orderRepository.findById(14L)).thenReturn(Optional.of(order14));
    PickupOrderRequest fullLoss = new PickupOrderRequest();
    fullLoss.setPaymentMethod("CASH");
    fullLoss.setLostWeightKg(6);
    assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class, () -> orderService.pickupOrder(14L, fullLoss)).getStatus());
  }

  @Test
  @SuppressWarnings("unchecked")
  void customerReportAggregatesAndValidatesDateRange() {
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.getCustomerReport(null, "2026-12-21")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.getCustomerReport("2026-12-21", "2026-12-10")).getStatus());
    assertEquals(HttpStatus.BAD_REQUEST,
        assertThrows(ApiException.class, () -> orderService.getCustomerReport("2026-02-30", "2026-12-21")).getStatus());

    Customer c1 = buildCustomer(1L, "Nguyen Thi Lan", 40);
    Customer c2 = buildCustomer(2L, "Tran Van Hung", 12);
    Customer c5 = buildCustomer(5L, "Vo Thu Trang", 8);
    Customer c6 = buildCustomer(6L, "Dang Gia Bao", 60);

    LaundryOrder o17 = buildOrder(17L, c5, ServiceCode.DRY_CLEAN, 45000, 12, 4, LocalDate.of(2026, 12, 10), OrderStatus.PICKED_UP);
    o17.setPickupDeadline(LocalDate.of(2026, 12, 12));
    o17.setPickedUpDate(LocalDate.of(2026, 12, 12));

    LaundryOrder o18 = buildOrder(18L, c6, ServiceCode.WASH_FOLD, 20000, 30, 9, LocalDate.of(2026, 12, 8), OrderStatus.PICKED_UP);
    o18.setPickupDeadline(LocalDate.of(2026, 12, 10));
    o18.setPickedUpDate(LocalDate.of(2026, 12, 14));
    o18.setStorageFee(33000);

    LaundryOrder o19 = buildOrder(19L, c1, ServiceCode.BEDDING, 30000, 20, 5, LocalDate.of(2026, 12, 12), OrderStatus.PICKED_UP);
    o19.setPickupDeadline(LocalDate.of(2026, 12, 14));
    o19.setPickedUpDate(LocalDate.of(2026, 12, 13));

    LaundryOrder o20 = buildOrder(20L, c2, ServiceCode.WASH_FOLD, 20000, 30, 3, LocalDate.of(2026, 12, 15), OrderStatus.PICKED_UP);
    o20.setRescheduleCount(1);
    o20.setRescheduleFee(6000);
    o20.setPickupDeadline(LocalDate.of(2026, 12, 17));
    o20.setPickedUpDate(LocalDate.of(2026, 12, 19));
    o20.setStorageFee(15000);

    LaundryOrder o21 = buildOrder(21L, c5, ServiceCode.DRY_CLEAN, 45000, 12, 2, LocalDate.of(2026, 12, 9), OrderStatus.PICKED_UP);
    o21.setPickupDeadline(LocalDate.of(2026, 12, 11));
    o21.setPickedUpDate(LocalDate.of(2026, 12, 11));

    when(orderRepository.findByStatusAndPickedUpDateBetweenOrderByIdAsc(
        OrderStatus.PICKED_UP, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 21)))
        .thenReturn(List.of(o17, o18, o19, o20, o21));

    Map<String, Object> report = orderService.getCustomerReport("2026-12-10", "2026-12-21");
    List<CustomerReportRow> rows = (List<CustomerReportRow>) report.get("rows");
    assertEquals(4, rows.size());

    assertEquals(1L, rows.get(0).getCustomerId());
    assertEquals(1, rows.get(0).getPickedUpCount());
    assertEquals(0, rows.get(0).getLateCount());
    assertEquals(150000, rows.get(0).getTotalAmount());

    assertEquals(2L, rows.get(1).getCustomerId());
    assertEquals(1, rows.get(1).getPickedUpCount());
    assertEquals(1, rows.get(1).getLateCount());
    assertEquals(81000, rows.get(1).getTotalAmount());

    assertEquals(5L, rows.get(2).getCustomerId());
    assertEquals(2, rows.get(2).getPickedUpCount());
    assertEquals(0, rows.get(2).getLateCount());
    assertEquals(270000, rows.get(2).getTotalAmount());

    assertEquals(6L, rows.get(3).getCustomerId());
    assertEquals(1, rows.get(3).getPickedUpCount());
    assertEquals(1, rows.get(3).getLateCount());
    assertEquals(213000, rows.get(3).getTotalAmount());
  }
}
