plugins {
    id("ru.lukesv.shared.service")
}

dependencies {
    implementation(libs.auth.shared)
    implementation(libs.shared.redis.starter)
    implementation(libs.spring.cloud.starter.gateway)
    testImplementation(libs.testcontainers)
}
