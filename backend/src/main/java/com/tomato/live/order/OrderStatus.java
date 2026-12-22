package com.tomato.live.order;
public enum OrderStatus {
  PLACED, ACCEPTED, READY, PICKED_UP, DELIVERED, CANCELLED;
  public boolean allows(OrderStatus to, String role) {
    return switch (to) {
      case ACCEPTED -> this == PLACED && role.equals("RESTAURANT");
      case READY -> this == ACCEPTED && role.equals("RESTAURANT");
      case PICKED_UP -> this == READY && role.equals("RIDER");
      case DELIVERED -> this == PICKED_UP && role.equals("RIDER");
      case CANCELLED -> role.equals("CUSTOMER") ? this == PLACED || this == ACCEPTED
          : (role.equals("RESTAURANT") || role.equals("ADMIN")) && (this == PLACED || this == ACCEPTED || this == READY);
      case PLACED -> false;
    };
  }
}
