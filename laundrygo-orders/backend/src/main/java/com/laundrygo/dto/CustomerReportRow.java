package com.laundrygo.dto;

public class CustomerReportRow {
  private final Long customerId;
  private final String customerName;
  private int pickedUpCount;
  private int lateCount;
  private int totalAmount;

  public CustomerReportRow(Long customerId, String customerName) {
    this.customerId = customerId;
    this.customerName = customerName;
  }

  public void addOrder(boolean late, int amount) {
    this.pickedUpCount += 1;
    if (late) {
      this.lateCount += 1;
    }
    this.totalAmount += amount;
  }

  public Long getCustomerId() { return customerId; }
  public String getCustomerName() { return customerName; }
  public int getPickedUpCount() { return pickedUpCount; }
  public int getLateCount() { return lateCount; }
  public int getTotalAmount() { return totalAmount; }
}
