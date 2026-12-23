import com.android.build.api.artifact.ScopedArtifact
import com.android.build.api.variant.ScopedArtifacts
import java.util.jar.JarOutputStream

plugins {
    id("com.android.application")
}

val software = providers.gradleProperty("software").map(String::toBooleanStrict).getOrElse(false)
val withServices = providers.gradleProperty("androidServices").map(String::toBooleanStrict).getOrElse(false)
if (withServices) {
    val version = providers.gradleProperty("compose.version").get()
    dependencies {
        implementation("org.jetbrains.compose.ui:ui-android-native-services:$version")
        androidTestImplementation("androidx.test:runner:1.7.0")
        androidTestImplementation("androidx.test.ext:junit:1.3.0")
    }
}

android {
    namespace = "org.jetbrains.compose.sample.androidnative"
    compileSdk = 35
    ndkVersion = "29.0.14206865"
    if (withServices) {
        sourceSets["androidTest"].java.srcDir("src/servicesTest/java")
    }
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["hasCode"] = withServices.toString()
        manifestPlaceholders["entryPoint"] =
            if (software) "Linework_onCreateSoftware" else "ANativeActivity_onCreate"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
}

// hasCode=false. Omit the unused R class that AGP generates even for a native-only app.
abstract class EmptyClasses : DefaultTask() {
    @get:OutputFile abstract val jar: RegularFileProperty

    @TaskAction fun writeEmptyJar() {
        JarOutputStream(jar.get().asFile.outputStream()).close()
    }
}

val stageAssets = rootProject.tasks.named<Sync>("stageComposeAssets")
val assetsDirectory = objects.directoryProperty().apply {
    set(layout.buildDirectory.dir("generated/composeAssets"))
}
stageAssets.configure { into(assetsDirectory) }

androidComponents.onVariants { variant ->
    variant.sources.assets?.addStaticSourceDirectory(assetsDirectory.get().asFile.path)
    variant.lifecycleTasks.registerPreBuild(stageAssets)
    if (!withServices) {
        val empty = tasks.register<EmptyClasses>(variant.computeTaskName("empty", "Classes"))
        variant.artifacts.forScope(ScopedArtifacts.Scope.PROJECT).use(empty)
            .toReplace(ScopedArtifact.CLASSES, EmptyClasses::jar)
    }

    val stage = rootProject.tasks.named<Sync>(variant.computeTaskName("stage", "JniLibs"))
    val output = objects.directoryProperty()
    stage.configure { into(output) }
    variant.lifecycleTasks.registerPreBuild(stage)
    variant.sources.jniLibs?.addGeneratedSourceDirectory(stage) { output }
}
