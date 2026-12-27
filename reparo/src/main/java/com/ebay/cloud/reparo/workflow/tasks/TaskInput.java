package com.ebay.cloud.reparo.workflow.tasks;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;


@Target({ ElementType.FIELD })
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface TaskInput {
	String alias() default "";
	
	String type() default "";

	boolean required() default false;

	String description() default "";
	
	String defaultValue() default "";
}
