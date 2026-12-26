import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.gradle.api.tasks.GradleBuild
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.Zip
import org.gradle.api.tasks.compile.JavaCompile

plugins {
    id("java")
}

val modRootDir = rootProject.projectDir.parentFile

repositories {
    mavenCentral()
}

val starsectorDirectory = file(
    providers.gradleProperty("starsectorDir")
        .getOrElse("${modRootDir.parentFile.parentFile}/starsector-core"),
)
val modsDirectory = file(
    providers.gradleProperty("modsDir")
        .getOrElse(modRootDir.parentFile.absolutePath),
)

dependencies {
    compileOnly("org.jetbrains:annotations:24.1.0")
    compileOnly(fileTree(mapOf("dir" to starsectorDirectory, "include" to listOf("*.jar"))))
    compileOnly(files(
        File(modsDirectory, "Nexerelin/jars/ExerelinCore.jar"),
        File(modsDirectory, "Particle Engine/jars/ParticleEngine.jar"),
        File(modsDirectory, "Console Commands/jars/lw_Console.jar"),
        File(modsDirectory, "LunaLib/jars/LunaLib.jar"),
        File(modsDirectory, "MagicLib/jars/MagicLib.jar"),
        File(modsDirectory, "SecondInCommand/jars/SecondInCommand.jar"),
        File(modsDirectory, "PatchLib/jars/PatchLib.jar"),
        File(modsDirectory, "PatchLib/jars/PatchLibAgent.jar"),
        File(modsDirectory, "PatchLib/jars/PatchLibAPI.jar"),
    ))
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

tasks.named<Jar>("jar") {
    archiveFileName.set("ShipMasterySystem.jar")
    destinationDirectory.set(file(modRootDir.resolve("jars")))
}

tasks.register("packageModJar") {
    group = "build"
    description = "Packages the mod JAR in the mod root jars directory."
    dependsOn(tasks.named("jar"))
}

tasks.register<GradleBuild>("compileStoryRules") {
    group = "build"
    description = "Compiles the mod-root campaign rules using the independent rules compiler project."
    dir = modRootDir.resolve("rulescompiler")
    tasks = listOf("compileRules")
    startParameter.projectProperties["debugRules"] = providers.gradleProperty("debugRules").getOrElse("false")
}

tasks.register("generateReleaseMetadata") {
    group = "build"
    description = "Updates the mod-root metadata files using the Gradle project version."
    inputs.file(modRootDir.resolve("mod_info.json"))
    inputs.file(modRootDir.resolve("shipmastery.version"))
    inputs.property("version", version.toString())
    doLast {
        val versionText = version.toString()
        val versionMatch = Regex("""^(\d+)\.(\d+)\.(\d+)$""").matchEntire(versionText)
            ?: throw GradleException("Expected a numeric major.minor.patch project version, got '$versionText'.")
        val versionParts = linkedMapOf(
            "major" to versionMatch.groupValues[1].toInt(),
            "minor" to versionMatch.groupValues[2].toInt(),
            "patch" to versionMatch.groupValues[3].toInt(),
        )

        listOf(
            "mod_info.json" to "version",
            "shipmastery.version" to "modVersion",
        ).forEach { (fileName, versionField) ->
            val metadataFile = File(modRootDir, fileName)
            val sourceText = metadataFile.readText(Charsets.UTF_8)
            val jsonText = sourceText.replace(Regex(",\\s*([}\\]])"), "\$1")
            @Suppress("UNCHECKED_CAST")
            val metadata = JsonSlurper().parseText(jsonText) as MutableMap<String, Any?>
            if (metadata[versionField] !is Map<*, *>) {
                throw GradleException("Expected '$versionField' to be an object in $fileName.")
            }
            if (metadata[versionField] == versionParts) return@forEach

            metadata[versionField] = versionParts
            val outputText = JsonOutput.prettyPrint(JsonOutput.toJson(metadata)) + "\n"
            metadataFile.writeText(outputText, Charsets.UTF_8)
        }
    }
}

tasks.register("preRelease") {
    group = "build"
    description = "Prepares release files directly in the mod root."
    dependsOn(tasks.named("jar"), tasks.named("compileStoryRules"), tasks.named("generateReleaseMetadata"))
}

tasks.register<Zip>("releaseMod") {
    group = "build"
    description = "Creates a release ZIP from files already present in the mod root."
    archiveFileName.set("Ship Mastery System.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    from(modRootDir) {
        include("LICENSE")
        include("README.md")
        include("changelog.txt")
        include("mod_info.json")
        include("shipmastery.version")
        include("data/**")
        include("graphics/**")
        include("sounds/**")
        include("jars/**")
        exclude("data/campaign/rules.yaml")
    }
}