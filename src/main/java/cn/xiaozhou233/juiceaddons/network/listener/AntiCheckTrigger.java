package cn.xiaozhou233.juiceaddons.network.listener;

/**
 * Server packets that can reveal that an automated module is being checked.
 * Each value maps to one AntiCheck setting on the modules that use it.
 */
public enum AntiCheckTrigger {
    HELD_SLOT,
    LOOK_AT,
    ROTATION,
    TELEPORT
}