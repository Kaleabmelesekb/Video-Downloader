# The download engine finds its own classes by name and reads its answers with Jackson.
-keep class com.yausername.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keep class org.apache.commons.io.** { *; }
-keepclasseswithmembernames class * { native <methods>; }
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn javax.naming.**
-dontwarn org.apache.commons.**
-dontwarn org.tukaani.**
-dontwarn com.github.luben.**
-dontwarn org.brotli.**
-dontwarn org.objectweb.**
-dontwarn org.slf4j.**
-dontwarn com.fasterxml.jackson.**
