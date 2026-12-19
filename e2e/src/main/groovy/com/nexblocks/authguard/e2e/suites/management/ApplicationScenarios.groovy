package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.common.ContextKeys
import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import com.nexblocks.authguard.e2e.suites.util.Logger
import com.nexblocks.authguard.e2e.suites.util.RandomFields
import groovy.json.JsonOutput
import org.apache.commons.lang3.RandomStringUtils
import io.restassured.RestAssured
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.Name
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class ApplicationScenarios {
    @ScenarioDefinition
    Scenario applicationsManagement() {
        return new Scenario.Builder()
                .name("General applications management")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::createApp))
                        .step(method(this::deactivateApp))
                        .step(method(this::activateApp))
                        .step(method(this::generateApiKey))
                        .step(method(this::getApiKeyByAppId))
                        .step(method(this::verifyApiKey))
                        .step(method(this::deleteApiKey))
                        .step(method(this::deleteApp))
                        .build())
                .build()
    }

    @ScenarioDefinition
    Scenario applicationsExtended() {
        return new Scenario.Builder()
                .name("Extended applications management")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::createAppWithExternalId))
                        .step(method(this::getAppByExternalId))
                        .step(method(this::updateApp))
                        .step(method(this::createAppPermission))
                        .step(method(this::grantAppPermission))
                        .step(method(this::revokeAppPermission))
                        .step(method(this::deleteAppPermission))
                        .step(method(this::getAppCryptoKeys))
                        .step(method(this::deleteApp))
                        .build())
                .build()
    }

    @Step(description = "Create account")
    @CircuitBreaker
    void createApp(ScenarioContext context, @Name(ContextKeys.idempotentKey) idempotentKey) {
        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.idempotentKey, idempotentKey)
                .body(JsonOutput.toJson([
                        name: "Test scenario app",
                        domain: "e2e"
                ]))
                .when()
                .post("/domains/{domain}/apps")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created app successfully {}", parsed.id)

        context.put(ContextKeys.app, parsed)
    }

    @Step(name = "Deactivate application")
    void deactivateApp(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .patch("/domains/{domain}/apps/{appId}/deactivate")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.active == false : "Account was not deactivated"
    }

    @Step(name = "Activate application")
    void activateApp(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .patch("/domains/{domain}/apps/{appId}/activate")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.active == true : "Account was not activated"
    }

    @Step(name = "Delete application")
    void deleteApp(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .delete("/domains/{domain}/apps/{appId}")
                .then()
                .statusCode(200)
                .extract()

        given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .get("/domains/{domain}/apps/{appId}")
                .then()
                .statusCode(404)
                .extract()
    }

    @Step(name = "Generate API key for application")
    void generateApiKey(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .when()
                .body(JsonOutput.toJson([
                        appId: app.id,
                        keyType: "jwtApiKey"
                ]))
                .post("/domains/{domain}/keys")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        context.put(ContextKeys.temporaryKey, parsed)
    }

    @Step(name = "Verify the API key")
    void verifyApiKey(ScenarioContext context) {
        def apiKey = context.get(ContextKeys.temporaryKey)
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .when()
                .body(JsonOutput.toJson([
                        key: apiKey.key,
                        keyType: "jwtApiKey"
                ]))
                .post("/domains/{domain}/keys/verify")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id == app.id
    }

    @Step(name = "Get API keys for application")
    void getApiKeyByAppId(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .get("/domains/{domain}/apps/{appId}/keys")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.size() == 1 // the returned key is hashed so we can't compare
    }

    @Step(name = "Delete API key for application")
    void deleteApiKey(ScenarioContext context) {
        def apiKey = context.get(ContextKeys.temporaryKey)

        given()
                .pathParam("domain", "e2e")
                .pathParam("apiKeyId", apiKey.id)
                .when()
                .delete("/domains/{domain}/keys/{apiKeyId}")
                .then()
                .statusCode(200)
                .extract()

        given()
                .pathParam("domain", "e2e")
                .pathParam("apiKeyId", apiKey.id)
                .when()
                .get("/domains/{domain}/keys/{apiKeyId}")
                .then()
                .statusCode(404)
                .extract()
    }

    @Step(description = "Create app with an external ID")
    @CircuitBreaker
    void createAppWithExternalId(ScenarioContext context) {
        // the externalId lookup route parses the ID as a long
        def externalId = RandomStringUtils.randomNumeric(9)

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.idempotentKey, UUID.randomUUID().toString())
                .body(JsonOutput.toJson([
                        externalId: externalId,
                        name      : "Test scenario app with external ID",
                        domain    : "e2e"
                ]))
                .when()
                .post("/domains/{domain}/apps")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created app successfully {}", parsed.id)

        context.put(ContextKeys.app, parsed)
        context.put("appExternalId", externalId)
    }

    @Step(description = "Get app by external ID")
    void getAppByExternalId(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def externalId = context.get("appExternalId")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("externalId", externalId)
                .when()
                .get("/domains/{domain}/apps/externalId/{externalId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == app.id.toString() : "Retrieved a different app"
    }

    @Step(description = "Update app")
    void updateApp(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def externalId = context.get("appExternalId")
        def newName = "Updated app name"

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .body(JsonOutput.toJson([
                        id        : app.id,
                        externalId: externalId,
                        name      : newName,
                        domain    : "e2e"
                ]))
                .when()
                .put("/domains/{domain}/apps/{appId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.name == newName : "App name was not updated"

        context.put(ContextKeys.app, parsed)
    }

    @Step(description = "Create permission for applications")
    @CircuitBreaker
    void createAppPermission(ScenarioContext context) {
        def permissionGroup = RandomFields.permissionGroup()
        def permissionName = RandomFields.permissionName()

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        group          : permissionGroup,
                        name           : permissionName,
                        domain         : "e2e",
                        forAccounts    : false,
                        forApplications: true
                ]))
                .when()
                .post("/domains/{domain}/permissions")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created permission successfully {} {}", parsed.name, parsed.id)

        context.put(ContextKeys.permissionGroup, permissionGroup)
        context.put(ContextKeys.permissionName, permissionName)
        context.put("appPermission", parsed)
    }

    @Step(description = "Grant permission to the app")
    void grantAppPermission(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def permissionGroup = (String) context.get(ContextKeys.permissionGroup)
        def permissionName = (String) context.get(ContextKeys.permissionName)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .body(JsonOutput.toJson([
                        action     : "GRANT",
                        permissions: [
                                [
                                        group: permissionGroup,
                                        name : permissionName
                                ]
                        ]
                ]))
                .when()
                .patch("/domains/{domain}/apps/{appId}/permissions")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.permissions != null : "No permissions were found in the response"
        assert parsed.permissions.find { it.group == permissionGroup && it.name == permissionName } != null :
                "Permission was not granted to the app"
    }

    @Step(description = "Revoke permission from the app")
    void revokeAppPermission(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def permissionGroup = (String) context.get(ContextKeys.permissionGroup)
        def permissionName = (String) context.get(ContextKeys.permissionName)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .body(JsonOutput.toJson([
                        action     : "REVOKE",
                        permissions: [
                                [
                                        group: permissionGroup,
                                        name : permissionName
                                ]
                        ]
                ]))
                .when()
                .patch("/domains/{domain}/apps/{appId}/permissions")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.permissions == null ||
                parsed.permissions.find { it.group == permissionGroup && it.name == permissionName } == null :
                "Permission was not revoked from the app"
    }

    @Step(description = "Delete app permission")
    void deleteAppPermission(ScenarioContext context) {
        def permission = context.get("appPermission")

        given()
                .pathParam("domain", "e2e")
                .pathParam("permissionId", permission.id)
                .when()
                .delete("/domains/{domain}/permissions/{permissionId}")
                .then()
                .statusCode(200)
                .extract()
    }

    @Step(description = "Get crypto keys of the app")
    void getAppCryptoKeys(ScenarioContext context) {
        def app = context.get(ContextKeys.app)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("appId", app.id)
                .when()
                .get("/domains/{domain}/apps/{appId}/crypto_keys")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof List : "Crypto keys response was not a list"
    }

}
