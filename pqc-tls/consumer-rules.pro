# The OkHttp interceptor is optional: apps without OkHttp never call it, so R8 must not fail on the missing classes.
-dontwarn okhttp3.**
