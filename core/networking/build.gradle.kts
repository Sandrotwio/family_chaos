plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:gameengine"))
    api(libs.coroutines.core)
    implementation(project(":core:audio"))
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.websockets)
    testImplementation(project(":games:animalchaos"))
    testImplementation(project(":games:rollingball"))
    testImplementation(project(":games:orchestra"))
}

// Runs a real host on this computer so the browser client can be tried without a phone.
tasks.register<JavaExec>("devHost") {
    group = "application"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("family.chaos.networking.DevHostKt")
    standardInput = System.`in`
}
