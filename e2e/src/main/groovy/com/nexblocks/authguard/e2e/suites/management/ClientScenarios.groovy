package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.common.ContextKeys
import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import com.nexblocks.authguard.e2e.suites.util.Logger
import com.nexblocks.authguard.e2e.suites.util.RandomFields
import groovy.json.JsonOutput
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class ClientScenarios {
    @ScenarioDefinition
    Scenario clientsManagement() {
        return new Scenario.Builder()
                .name("General clients management")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::createClient))
                        .step(method(this::getClientById))
                        .step(method(this::getClientByExternalId))
                        .step(method(this::getClientsByDomain))
                        .step(method(this::deactivateClient))
                        .step(method(this::activateClient))
                        .step(method(this::generateApiKey))
                        .step(method(this::getClientApiKeys))
                        .step(method(this::deleteClient))
                        .build())
                .build()
    }

    @Step(description = "Create client")
    @CircuitBreaker
    void createClient(ScenarioContext context) {
        def userAccount = context.global().get(ContextKeys.createdAccount)
        def externalId = "client-" + RandomFields.username()

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.idempotentKey, UUID.randomUUID().toString())
                .body(JsonOutput.toJson([
                        externalId: externalId,
                        name      : "Test client",
                        accountId : userAccount.id,
                        clientType: "AUTH",
                        domain    : "e2e"
                ]))
                .when()
                .post("/domains/{domain}/clients")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created client successfully {}", parsed.id)

        context.put(ContextKeys.app, parsed)
        context.put("clientExternalId", externalId)
    }

    @Step(description = "Get client by ID")
    void getClientById(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .get("/domains/{domain}/clients/{clientId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == client.id.toString() : "Retrieved a different client"
        assert parsed.name == client.name : "Client name did not match"
        assert parsed.clientType == "AUTH" : "Client type did not match"
    }

    @Step(description = "Get client by external ID")
    void getClientByExternalId(ScenarioContext context) {
        def client = context.get(ContextKeys.app)
        def externalId = context.get("clientExternalId")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("externalId", externalId)
                .when()
                .get("/domains/{domain}/clients/externalId/{externalId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == client.id.toString() : "Retrieved a different client"
    }

    @Step(description = "Get clients by domain")
    void getClientsByDomain(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .when()
                .get("/domains/{domain}/clients")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof List : "Clients response was not a list"
        assert parsed.find { it.id.toString() == client.id.toString() } != null :
                "Created client was not listed in the domain clients"
    }

    @Step(description = "Deactivate client")
    void deactivateClient(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .patch("/domains/{domain}/clients/{clientId}/deactivate")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.active == false : "Client was not deactivated"
    }

    @Step(description = "Activate client")
    void activateClient(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .patch("/domains/{domain}/clients/{clientId}/activate")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.active == true : "Client was not activated"
    }

    @Step(description = "Generate API key for client")
    void generateApiKey(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        forClient: true,
                        appId    : client.id,
                        keyType  : "default"
                ]))
                .when()
                .post("/domains/{domain}/keys")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Generated client API key successfully")

        context.put(ContextKeys.temporaryKey, parsed)
    }

    @Step(description = "Get API keys of client")
    void getClientApiKeys(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .get("/domains/{domain}/clients/{clientId}/keys")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.size() == 1 // the returned key is hashed so we can't compare
    }

    @Step(description = "Delete client")
    void deleteClient(ScenarioContext context) {
        def client = context.get(ContextKeys.app)

        given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .delete("/domains/{domain}/clients/{clientId}")
                .then()
                .statusCode(200)
                .extract()

        given()
                .pathParam("domain", "e2e")
                .pathParam("clientId", client.id)
                .when()
                .get("/domains/{domain}/clients/{clientId}")
                .then()
                .statusCode(404)
                .extract()
    }
}
