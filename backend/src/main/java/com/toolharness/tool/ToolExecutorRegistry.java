package com.toolharness.tool;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ToolExecutorRegistry {

    private final Map<String, ToolExecutor> executorsByKey;

    public ToolExecutorRegistry(List<ToolExecutor> executors) {
        this.executorsByKey = executors.stream()
                .collect(Collectors.toUnmodifiableMap(ToolExecutor::executorKey, Function.identity()));
    }

    public Optional<ToolExecutor> findExecutor(String executorKey) {
        if (executorKey == null || executorKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(executorsByKey.get(executorKey));
    }

    public boolean hasExecutor(String executorKey) {
        return findExecutor(executorKey).isPresent();
    }

    public Set<String> registeredKeys() {
        return executorsByKey.keySet();
    }
}
