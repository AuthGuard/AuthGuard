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

class AccountLookupScenarios {
    @ScenarioDefinition
    Scenario accountLookups() {
        return new Scenario.Builder()
                .name("Account lookups and related entities")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::createAccount))
                        .step(method(this::getAccountByIdentifier))
                        .step(method(this::identifierExists))
                        .step(method(this::identifierDoesNotExist))
                        .step(method(this::getAccountByExternalId))
                        .step(method(this::getAccountByEmail))
                        .step(method(this::getAccountApps))
                        .step(method(this::getAccountCryptoKeys))
                        .step(method(this::getAccountSessions))
                        .step(method(this::updateAccountName))
                        .step(method(this::deleteAccount))
                        .build())
                .build()
    }

    @Step(description = "Create account")
    @CircuitBreaker
    void createAccount(ScenarioContext context) {
        def username = RandomFields.username()
        def email = RandomFields.email()
        def externalId = "ext-" + RandomFields.username()

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.idempotentKey, UUID.randomUUID().toString())
                .body(JsonOutput.toJson([
                        externalId: externalId,
                        email     : [email: email, verified: false],
                        domain    : "e2e",
                        identifiers: [
                                [
                                        identifier: username,
                                        type      : "USERNAME",
                                        active    : true
                                ]
                        ],
                        "plainPassword": RandomFields.password()
                ]))
                .when()
                .post("/domains/{domain}/accounts")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created account successfully {}", parsed.id)

        // accounts in domain 'e2e' are assigned the default role 'test-role' by configuration
        assert parsed.roles != null : "Account was created without roles"
        assert parsed.roles.contains("test-role") : "Account was not assigned the default domain role"

        context.put(ContextKeys.createdAccount, parsed)
        context.put("accountUsername", username)
        context.put("accountEmail", email)
        context.put("accountExternalId", externalId)
    }

    @Step(description = "Get account by identifier")
    void getAccountByIdentifier(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)
        def username = context.get("accountUsername")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("identifier", username)
                .when()
                .get("/domains/{domain}/accounts/identifier/{identifier}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == account.id.toString() : "Retrieved a different account"
    }

    @Step(description = "Check if identifier exists")
    void identifierExists(ScenarioContext context) {
        def username = context.get("accountUsername")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("identifier", username)
                .when()
                .get("/domains/{domain}/accounts/identifier/{identifier}/exists")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.success == true : "Identifier was not found"
    }

    @Step(description = "Check if a missing identifier exists")
    void identifierDoesNotExist(ScenarioContext context) {
        given()
                .pathParam("domain", "e2e")
                .pathParam("identifier", "nonexistent-identifier")
                .when()
                .get("/domains/{domain}/accounts/identifier/{identifier}/exists")
                .then()
                .statusCode(404)
                .extract()
    }

    @Step(description = "Get account by external ID")
    void getAccountByExternalId(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)
        def externalId = context.get("accountExternalId")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("externalId", externalId)
                .when()
                .get("/domains/{domain}/accounts/externalId/{externalId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == account.id.toString() : "Retrieved a different account"
    }

    @Step(description = "Get account by email")
    void getAccountByEmail(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)
        def email = context.get("accountEmail")

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("email", email)
                .when()
                .get("/domains/{domain}/accounts/email/{email}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.id.toString() == account.id.toString() : "Retrieved a different account"
    }

    @Step(description = "Get applications of the account")
    void getAccountApps(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}/apps")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof List : "Apps response was not a list"
    }

    @Step(description = "Get crypto keys of the account")
    void getAccountCryptoKeys(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}/crypto_keys")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof List : "Crypto keys response was not a list"
    }

    @Step(description = "Get sessions of the account")
    void getAccountSessions(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}/sessions")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.items != null : "Sessions response had no items field"
    }

    @Step(description = "Update account name fields")
    void updateAccountName(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)
        def firstName = RandomFields.username()
        def lastName = RandomFields.username()

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .body(JsonOutput.toJson([
                        firstName: firstName,
                        lastName : lastName
                ]))
                .when()
                .patch("/domains/{domain}/accounts/{accountId}")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.firstName == firstName : "First name was not updated"
        assert parsed.lastName == lastName : "Last name was not updated"
    }

    @Step(description = "Delete account")
    void deleteAccount(ScenarioContext context) {
        def account = context.get(ContextKeys.createdAccount)

        given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .when()
                .delete("/domains/{domain}/accounts/{accountId}")
                .then()
                .statusCode(200)
                .extract()

        given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", account.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}")
                .then()
                .statusCode(404)
                .extract()
    }
}
