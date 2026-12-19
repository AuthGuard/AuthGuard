package com.nexblocks.authguard.e2e.suites.management

import com.auth0.jwt.*
import com.nexblocks.authguard.e2e.suites.common.ContextKeys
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
import com.auth0.jwt.JWT;

import static io.restassured.RestAssured.given

class TrackingSessionsScenarios {
    @ScenarioDefinition
    Scenario trackingSessions() {
        return new Scenario.Builder()
                .name("Tracking sessions scenario")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)
                        .step(method(this::authenticate))
                        .step(method(this::getAccountSessions))
                        .step(method(this::deleteTrackingSession))
                        .step(method(this::refresh))
                        .build())
                .build();
    }

    @Step(description = "Generate access token")
    @CircuitBreaker
    void authenticate(ScenarioContext context) {
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)
        def password = context.global().get(ContextKeys.accountPassword)

        def response = given()
                .pathParam("domain", "e2e")
                .body(JsonOutput.toJson([
                        identifier: identifiers[0].identifier,
                        password: password,
                        domain: "e2e"
                ]))
                .when()
                .post("/domains/{domain}/auth/exchange?from=basic&to=accessToken")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 200)

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Generated access token successfully {}", parsed)

        def decoded = JWT.decode(parsed.token)
        def trackingSession = decoded.getClaim("sid").asString()

        assert trackingSession != null : "Tracking session claim 'sid' was null"

        context.put(ContextKeys.trackingSession, trackingSession)
        context.put(ContextKeys.token, parsed.token)
        context.put(ContextKeys.refreshToken, parsed.refreshToken)
    }

    @Step(name = "Get account sessions")
    @CircuitBreaker
    void getAccountSessions(ScenarioContext context) {
        def trackingSession = context.get(ContextKeys.trackingSession)
        def userAccount = context.global().get(ContextKeys.createdAccount)

        def response = given()
                .pathParam("domain", "e2e")
                .pathParam("accountId", userAccount.id)
                .when()
                .get("/domains/{domain}/accounts/{accountId}/sessions")
                .then()
                .statusCode(200)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.items != null : "Sessions list was null"
        assert parsed.items.find { it.id.toString() == trackingSession.toString() || it.sessionToken == trackingSession } != null :
                "The tracking session was not listed in the account sessions"
    }

    @Step(name = "Delete tracking session")
    @CircuitBreaker
    void deleteTrackingSession(ScenarioContext context) {
        def trackingSession = context.get(ContextKeys.trackingSession)

        given()
                .pathParam("domain", "e2e")
                .pathParam("sessionToken", trackingSession)
                .when()
                .delete("/domains/{domain}/tracking_sessions/{sessionToken}")
                .then()
                .statusCode(200)
    }

    @Step(name = "Refresh token with a terminated session")
    void refresh(ScenarioContext context) {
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

        assert parsed.code == "AT.034"
    }
}
