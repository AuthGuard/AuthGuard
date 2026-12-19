package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class AdminScenarios {
    @ScenarioDefinition
    Scenario adminEndpoints() {
        return new Scenario.Builder()
                .name("Admin endpoints")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::getConfig))
                        .step(method(this::getBindings))
                        .step(method(this::anonymousRequestIsDenied))
                        .build())
                .build()
    }

    @Step(description = "Get server configuration")
    @CircuitBreaker
    void getConfig(ScenarioContext context) {
        def response = given()
                .when()
                .get("/admin/config")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof Map : "Config response was not an object"
    }

    @Step(description = "Get server bindings")
    void getBindings(ScenarioContext context) {
        def response = given()
                .when()
                .get("/admin/bindings")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed != null : "Bindings response was null"
    }

    @Step(description = "Request admin endpoints without credentials")
    void anonymousRequestIsDenied(ScenarioContext context) {
        given()
                .header(Headers.anonymous, 1)
                .when()
                .get("/admin/config")
                .then()
                .statusCode(403)
                .extract()

        given()
                .header(Headers.anonymous, 1)
                .when()
                .get("/admin/bindings")
                .then()
                .statusCode(403)
                .extract()
    }
}
