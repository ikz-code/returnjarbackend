package com.returnjar.model;

import java.util.List;

public record DashboardView(long toReturn, long refundPending, long completed, List<ReturnView> returns) {}
