# El extractor y Rhino encuentran estas clases por nombre al interpretar JavaScript.
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter

# JavaBeans solo se usa en el conversor opcional de objetos Java de Rhino;
# el extractor pasa cadenas y números. Android no incluye java.beans.
-dontwarn java.beans.BeanDescriptor
-dontwarn java.beans.BeanInfo
-dontwarn java.beans.IntrospectionException
-dontwarn java.beans.Introspector
-dontwarn java.beans.PropertyDescriptor

# NewPipe fuerza el intérprete: el compilador JIT opcional de Rhino no se usa en Android.
-dontwarn jdk.dynalink.**
