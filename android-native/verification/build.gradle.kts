plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
}

kotlin {
    val tests = sourceSets.create("androidNativeTest") {
        dependsOn(sourceSets.getByName("commonTest"))
        dependencies {
            implementation(kotlin("test"))
            implementation(project(":ui-test"))
            implementation(project(":material"))
            implementation(project(":material3"))
            implementation(project(":animation-graphics"))
            implementation(project(":adaptive"))
            implementation(project(":navigation-compose"))
        }
    }

    listOf(androidNativeArm64(), androidNativeArm32(), androidNativeX64(), androidNativeX86()).forEach {
        it.compilations.getByName("test").defaultSourceSet.dependsOn(tests)
    }
}
