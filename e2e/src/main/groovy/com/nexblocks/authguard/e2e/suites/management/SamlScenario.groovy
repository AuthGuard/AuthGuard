package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.common.ContextKeys
import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import com.nexblocks.authguard.e2e.suites.util.Logger
import groovy.json.JsonOutput
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class SamlScenario {
    @ScenarioDefinition
    Scenario samlBasicLoginScenario() {
        return new Scenario.Builder()
                .name("SAML basic login scenario")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::createSsoClient))
                        .step(method(this::createApiKey))
                        .build())
                .build();
    }

    @Step(description = "Create SSO client")
    @CircuitBreaker
    void createSsoClient(ScenarioContext context) {
        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.idempotentKey, UUID.randomUUID().toString())
                .body(JsonOutput.toJson([
                        name: "Test SAML SSO app",
                        clientType: "SSO",
                        domain: "e2e",
                        uri: "urn:test-client",
                        baseUrl: "http://localhost:3000/saml/acs"
                ]))
                .when()
                .post("/domains/{domain}/clients")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created SAML SSO app successfully {}", parsed.id)

        context.put(ContextKeys.app, parsed)
    }

    @Step
    void createApiKey(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        forClient: true,
                        appId: app.id,
                        keyType: "default"
                ]))
                .when()
                .post("/domains/{domain}/keys")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Generated SAML SSO API key successfully {}", parsed.key)

        context.put(ContextKeys.key, parsed.key)
    }
}
