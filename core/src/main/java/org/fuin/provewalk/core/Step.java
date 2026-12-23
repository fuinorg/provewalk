package org.fuin.provewalk.core;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Binds a module to the sentence that calls it in a journey. */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Step {

    /** Name of the parameter that selects the surface. */
    String SURFACE_PARAMETER = "surface";

    /**
     * Sentence with parameters in braces, such as {@code {identity} approves {document} on {surface}}. A journey
     * writes a parameter value either as a single word or in double quotes.
     */
    String value();

    /**
     * Interface through which the module acts. It has one implementation per supported surface, and the sentence must
     * contain the parameter {@value #SURFACE_PARAMETER}. {@code Void.class} means that the module uses no surface.
     */
    Class<?> surface() default Void.class;
}
