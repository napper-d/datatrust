package com.example.datatrust.suite;

/**
 * 用例声明的 golden 文件不存在。HTTP 422（契约不满足）。
 *
 * <p>golden 缺失时不允许导入：没有基线就无法判定一致性，运行结果没有意义。
 */
public class MissingGoldenException extends RuntimeException {

    private final String caseId;
    private final String path;

    public MissingGoldenException(String caseId, String path) {
        super("用例 " + caseId + " 的 golden 不存在：" + path);
        this.caseId = caseId;
        this.path = path;
    }

    public String getCaseId() {
        return caseId;
    }

    public String getPath() {
        return path;
    }
}
