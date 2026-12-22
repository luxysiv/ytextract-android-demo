// AGP 9.5 dùng built-in Kotlin; khai báo KGP 2.5.0 để cấu hình compilerOptions
// và tránh lỗi deprecated Configuration.setVisible() của KGP cũ trên Gradle 9.9.
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
}
