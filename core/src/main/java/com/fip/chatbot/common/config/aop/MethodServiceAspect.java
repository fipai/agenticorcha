package com.nxin.chatbot.common.config.aop;

import com.alibaba.fastjson2.JSONObject;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.springframework.stereotype.Component;

import java.io.StringWriter;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

/**
 * service API记录切面
 *
 * @author slj
 * @date 2023/08/10 09:32
 **/
@Aspect
@Component
public class MethodServiceAspect {

    private static final Logger logger = LoggerFactory.getLogger(MethodServiceAspect.class);

//    private static boolean LOG_RETURN = false;

    @Pointcut("execution(public * com.nxin.chatbot.*.controller.*.*(..))")
    public void method() {
    }

    @Around("method()")
    public Object methodAround(ProceedingJoinPoint joinPoint) throws Throwable {
        Object obj = null;
        long start = System.currentTimeMillis();
        obj = joinPoint.proceed();
        long end = System.currentTimeMillis();

        JSONObject json = new JSONObject();
        Marker marker = MarkerFactory.getMarker("TIME");

        json.put("className", joinPoint.getSignature().getDeclaringTypeName());
        json.put("sign", joinPoint.getSignature().getName());
        json.put("param", dump(joinPoint.getArgs()));
        json.put("elapsedTime", end - start);
        logger.info(marker, json.toJSONString());
        return obj;
    }

    private String dump(Object o){
        if(o == null)
        {
            return "null";
        }
        Class<?> oClass = o.getClass();
        if(isSimpleClass(oClass))
        {
            return String.valueOf(o);
        }
        if(isArray(oClass))
        {
            StringWriter writer = new StringWriter();
            writer.write("[");
            if(isIterable(o.getClass()))
            {
                Iterator<?> iterator = ((Iterable<?>) o).iterator();
                while (iterator.hasNext())
                {
                    Object obj = iterator.next();
                    writer.write(dump(obj));
                    if(iterator.hasNext())
                    {
                        writer.write(",");
                    }
                }
            }
            else
            {
                for (int i = 0, j = Array.getLength(o); i < j; i++)
                {
                    writer.write(dump(Array.get(o, i)));
                    if(i != (j - 1))
                    {
                        writer.write(",");
                    }
                }
            }
            writer.write("]");
            return writer.toString();
        }
        return toString(o);
    }

    private boolean isSimpleClass(Class<?> clazz)
    {
        return clazz.isPrimitive() || clazz == Long.class || clazz == String.class || clazz == Integer.class || clazz == Boolean.class || clazz == Double.class || clazz == Short.class || clazz == Byte.class;
    }

    private boolean isArray(Class<?> clazz)
    {
        return clazz.isArray() || isIterable(clazz);
    }

    private boolean isIterable(Class<?> clazz)
    {
        return Iterable.class.isAssignableFrom(clazz);
    }

    public String toString(Object o) {
        // JDK 模块对象（如 java.util.concurrent.*）在 Java 17+ 下禁止反射私有字段，直接走默认字符串避免 InaccessibleObjectException
        Package pkg = o.getClass().getPackage();
        if (pkg != null && pkg.getName().startsWith("java.")) {
            return String.valueOf(o);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(o.getClass().getSimpleName()).append("(");

        Field[] fields = o.getClass().getDeclaredFields();
        for (Field field : fields) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(o);
                if (value != null) {
                    sb.append(field.getName()).append("=").append(value).append(", ");
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 反射不可访问时跳过该字段，避免影响主流程
            }
        }

        if (sb.length() > 1) {
            sb.delete(sb.length() - 2, sb.length());
        }
        sb.append(")");

        return sb.toString();
    }

}
