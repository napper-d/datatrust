package com.example.datatrust.config;

/**
 * 找不到契约包目录。HTTP 404。
 */
public class PackNotFoundException extends RuntimeException {

    public PackNotFoundException(String packId, java.util.List<java.nio.file.Path> tried) {
        super("找不到契约包 " + packId + "，已尝试：" + tried);
    }
}
