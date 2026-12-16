package com.devicemon.alert.enums;

public enum CloseReason {
    /** A metric came back within the rule's threshold (the normal auto-close). */
    RECOVERED,
    RULE_DISABLED,
    RULE_DELETED,
    DEVICE_DEACTIVATED
}
