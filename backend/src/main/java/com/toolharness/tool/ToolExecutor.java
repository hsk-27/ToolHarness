package com.toolharness.tool;

import java.util.Map;

public interface ToolExecutor {

    String executorKey();

    Map<String, Object> execute(ToolExecutionContext context);
}
