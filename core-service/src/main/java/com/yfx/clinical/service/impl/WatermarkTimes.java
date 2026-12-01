package com.yfx.clinical.service.impl;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 连接器增量水位线时间解析与比较工具类。
 * 统一兼容 ISO（yyyy-MM-ddTHH:mm:ss）与 JDBC（yyyy-MM-dd HH:mm:ss[.SSS]）两种时间戳格式，
 * 所有水位线比较必须基于 LocalDateTime 精确时序而非字典序，水位线统一以 ISO 格式存储。
 */
public final class WatermarkTimes {

    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private WatermarkTimes() {
    }

    /**
     * 解析水位线时间字符串，兼容 ISO 与 JDBC（含空格与毫秒尾巴）两种格式。
     *
     * @param watermark 水位线时间字符串
     * @return 解析后的 LocalDateTime；输入为空时返回 null
     * @throws IllegalArgumentException 当格式无法解析时抛出
     */
    public static LocalDateTime parse(String watermark) {
        if (watermark == null || watermark.isBlank()) {
            return null;
        }
        String normalized = watermark.trim();
        if (normalized.contains(" ") && !normalized.contains("T")) {
            normalized = normalized.replace(' ', 'T');
        }
        int dotIndex = normalized.indexOf('.');
        if (dotIndex > 0) {
            normalized = normalized.substring(0, dotIndex);
        }
        try {
            return LocalDateTime.parse(normalized, ISO_FORMATTER);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("无法解析水位线时间: " + watermark, e);
        }
    }

    /**
     * 格式化 LocalDateTime 为标准 ISO 水位线存储格式。
     *
     * @param value 时间对象
     * @return ISO 格式字符串（yyyy-MM-ddTHH:mm:ss）
     */
    public static String format(LocalDateTime value) {
        return value == null ? null : ISO_FORMATTER.format(value);
    }

    /**
     * 判断存量水位线是否早于给定阈值时间（即应包含该阈值时刻的新数据）。
     * 水位线为空时视为从未抽取（返回 true）。
     *
     * @param watermark 存量水位线字符串（ISO 或 JDBC 格式）
     * @param threshold 阈值时间
     * @return 当水位线早于阈值时返回 true
     */
    public static boolean isBeforeThreshold(String watermark, LocalDateTime threshold) {
        LocalDateTime wm = parse(watermark);
        return wm == null || wm.isBefore(threshold);
    }
}
