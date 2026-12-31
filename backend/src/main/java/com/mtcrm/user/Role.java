package com.mtcrm.user;

/**
 * Persisted role values are kept stable for database/API compatibility.
 * HR and RECRUITER are legacy enum names; display labels use CRM terminology.
 */
public enum Role {
    SUPER_ADMIN("Super Admin"),
    COMPANY_ADMIN("Company Admin"),
    HR("Sales Manager"),
    RECRUITER("Sales Representative"),
    EMPLOYEE("Employee");

    private final String displayName;

    Role(String displayName) { this.displayName = displayName; }

    public String displayName() { return displayName; }
}
