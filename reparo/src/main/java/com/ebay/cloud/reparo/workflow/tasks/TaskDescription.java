package com.ebay.cloud.reparo.workflow.tasks;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ ElementType.TYPE })
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface TaskDescription {
	String description() default "";
	
	boolean mockable() default false;

	String outputExample() default "";
}
