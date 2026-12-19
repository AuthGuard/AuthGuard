package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.common.ContextKeys
import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import com.nexblocks.authguard.e2e.suites.util.Logger
import com.nexblocks.authguard.e2e.suites.util.ResponseAssertions
import groovy.json.JsonOutput
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class AuthScenarios {
    @ScenarioDefinition
    Scenario authentication() {
        return new Scenario.Builder()
                .name("Authentication and logout")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::authenticateWithWrongPassword))
                        .step(method(this::authenticate))
                        .step(method(this::getExchangeAttempts))
                        .step(method(this::logout))
                        .step(method(this::refreshAfterLogout))
                        .step(method(this::disallowedExchange))
                        .step(method(this::getAccountLocks))
                        .build())
                .build()
    }

    @Step(description = "Authenticate with a wrong password")
    void authenticateWithWrongPassword(ScenarioContext context) {
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)

        given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        identifier: identifiers[0].identifier,
                        password  : "wrong_password",
                        domain    : "e2e"
                ]))
                .when()
                .post("/domains/{domain}/auth/authenticate")
                .then()
                .statusCode(400)
                .extract()
    }

    @Step(description = "Authenticate")
    @CircuitBreaker
    void authenticate(ScenarioContext context) {
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)
        def password = context.global().get(ContextKeys.accountPassword)

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        identifier: identifiers[0].identifier,
                        password  : password,
                        domain    : "e2e"
                ]))
                .when()
                .post("/domains/{domain}/auth/authenticate")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 200)

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Authenticated successfully {}", parsed)

        assert parsed.token != null : "Token was not generated"

        context.put(ContextKeys.token, parsed.token)
        context.put(ContextKeys.refreshToken, parsed.refreshToken)
    }

    @Step(description = "Get exchange attempts of the account")
    void getExchangeAttempts(ScenarioContext context) {
        def userAccount = context.global().get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .queryParam("entityId", userAccount.id)
                .when()
                .get("/domains/{domain}/auth/exchange/attempts")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed instanceof List : "Exchange attempts response was not a list"
        assert parsed.size() > 0 : "No exchange attempts were recorded for the account"
        assert parsed.find { it.exchangeFrom == "basic" && it.exchangeTo == "accessToken" } != null :
                "The basic-to-accessToken exchange attempt was not recorded"
    }

    @Step(description = "Logout")
    void logout(ScenarioContext context) {
        def refreshToken = context.get(ContextKeys.refreshToken)

        given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        token: refreshToken
                ]))
                .when()
                .post("/domains/{domain}/auth/logout")
                .then()
                .statusCode(200)
                .extract()
    }

    @Step(description = "Refresh token after logout")
    void refreshAfterLogout(ScenarioContext context) {
        def refreshToken = context.get(ContextKeys.refreshToken)

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        token: refreshToken
                ]))
                .when()
                .post("/domains/{domain}/auth/exchange?from=refresh&to=accessToken")
                .then()
                .statusCode(400)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.code == "TK.022"
    }

    @Step(description = "Attempt a disallowed exchange")
    void disallowedExchange(ScenarioContext context) {
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)
        def password = context.global().get(ContextKeys.accountPassword)

        given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        identifier: identifiers[0].identifier,
                        password  : password,
                        domain    : "e2e"
                ]))
                .when()
                .post("/domains/{domain}/auth/exchange?from=basic&to=encryptedToken")
                .then()
                .statusCode(400)
                .extract()
    }

    @Step(description = "Get account locks")
    void getAccountLocks(ScenarioContext context) {
        def userAccount = context.global().get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", userAccount.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}/locks")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        // the account-locker plugin is not part of the test distribution, so no locks are
        // expected; this only verifies that the endpoint responds correctly
        assert parsed instanceof List : "Locks response was not a list"
    }
}
