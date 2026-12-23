plugins {
    `java-library`
    `maven-publish`
}

group = "org.jetbrains.compose.ui"
version = providers.gradleProperty("compose.version").getOrElse("0.0.0-android-native")

val sdk = providers.environmentVariable("ANDROID_HOME").orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
dependencies {
    compileOnly(files(sdk.map { "$it/platforms/android-35/android.jar" }))
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 8
}

publishing {
    publications.create<MavenPublication>("services") {
        from(components["java"])
    }
    repositories.maven {
        name = "androidNative"
        url = file("../build/repo").toURI()
    }
}
