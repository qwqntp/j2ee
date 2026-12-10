package com.j2ee.tour.support;

import org.springframework.ai.tool.annotation.Tool;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ToolReflection {

    private ToolReflection() {
    }

    public static Set<String> toolNames(Class<?> type) {
        Set<String> names = new LinkedHashSet<>();
        for (Method method : type.getDeclaredMethods()) {
            if (method.isAnnotationPresent(Tool.class)) {
                names.add(method.getName());
            }
        }
        return names;
    }
}
