package com.nexblocks.authguard.e2e.suites.management

import com.nexblocks.authguard.e2e.suites.common.ContextKeys
import com.nexblocks.authguard.e2e.suites.util.Headers
import com.nexblocks.authguard.e2e.suites.util.Json
import com.nexblocks.authguard.e2e.suites.util.Logger
import com.nexblocks.authguard.e2e.suites.util.ResponseAssertions
import groovy.json.JsonOutput
import org.apache.commons.lang3.RandomStringUtils
import org.scenario.annotations.CircuitBreaker
import org.scenario.annotations.ScenarioDefinition
import org.scenario.annotations.Step
import org.scenario.definitions.Scenario
import org.scenario.definitions.ScenarioContext
import org.scenario.definitions.ScenarioFlow
import static com.nexblocks.authguard.e2e.suites.util.Steps.method

import static io.restassured.RestAssured.given

class OpenIDConnectScenario {
    @ScenarioDefinition
    Scenario openIdConnectAuthCodeFlow() {
        return new Scenario.Builder()
                .name("OpenID Connect auth code flow")
                .flow(new ScenarioFlow.Builder()
                        .instance(this)

                        // create client
                       .step(method(this::createSsoClient))
                       .step(method(this::createApiKey))

                        // normal auth code flow
                       .step(method(this::getLoginPage))
                       .step(method(this::getAuthorizationCode))
                       .step(method(this::exchangeAuthorizationCode))
                       .step(method(this::refresh))

                        // PKCE
                       .step(method(this::getLoginPagePkce))
                       .step(method(this::getAuthorizationCodePkce))
                       .step(method(this::exchangeAuthorizationCodePkce))
                       .step(method(this::exchangeAuthorizationCodePkceInvalidVerifier))
                       .step(method(this::refresh))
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
                        name: "Test SSO app",
                        clientType: "SSO",
                        domain: "e2e",
                        baseUrl: "http://localhost:8080"
                ]))
                .when()
                .post("/domains/{domain}/clients")
                .then()
                .statusCode(201)
                .extract()

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Created SSO app successfully {}", parsed.id)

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

        Logger.get().info("Generated SSO API key successfully {}", parsed.key)

        context.put(ContextKeys.key, parsed.key)
    }

    @Step(description = "Get login page")
    @CircuitBreaker
    void getLoginPage(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def state = RandomStringUtils.randomAlphanumeric(5)
        def url = String.format("/oidc/e2e/auth?client_id=%s&scope=oidc&" +
                "response_type=code&" +
                "redirect_uri=http://localhost:8080/handler&state=%s", app.id, state)

        def response = given()
                .header(Headers.anonymous, 1)
                .when()
                .redirects().follow(false)
                .get(url)
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 302)

        def redirectUrl = response.header(Headers.httpLocation)
        def regex = ".*/oidc/e2e/login\\?redirect_uri=http://localhost:8080/handler&token=.+"

        assert redirectUrl.matches(regex) : "Redirect URL '" + redirectUrl + "' doesn't match the expected regex"

        def token = redirectUrl.substring(redirectUrl.indexOf("token=") + 6)

        assert token != null : "Token in URL was null"

        context.put(ContextKeys.authorizationCodeRequestToken, token)

        // navigate to the login page

        def loginPageResponse = given()
                .header(Headers.anonymous, 1)
                .when()
                .redirects().follow(false)
                .get(redirectUrl)
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(loginPageResponse, 200)

        def csrfToken = loginPageResponse.cookie("CSRF-TOKEN")

        context.put(ContextKeys.csrfToken, csrfToken)
    }

    @Step(description = "Get authorization code")
    @CircuitBreaker
    void getAuthorizationCode(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)
        def password = context.global().get(ContextKeys.accountPassword)
        def token = context.get(ContextKeys.authorizationCodeRequestToken)
        def csrfToken = context.get(ContextKeys.csrfToken)

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .header("X-CSRF-TOKEN", csrfToken)
                .header(Headers.contentType, "application/json")
                .body(JsonOutput.toJson([
                        requestToken: token,
                        clientId    : app.id.toString(),
                        redirectUri : "http://localhost:8080/handler",
                        identifier  : identifiers[0].identifier,
                        password    : password
                ]))
                .when()
                .post("/oidc/{domain}/auth")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 302)

        def redirectUrl = response.header(Headers.httpLocation)
        def regex = "http://localhost:8080/handler\\?code=.+&state=.+"

        assert redirectUrl.matches(regex) : "Redirect URL '" + redirectUrl + "' doesn't match the expected regex"

        // the server URL-encodes the base64 code in the Location header; decode it
        // so rest-assured's form encoding produces the original token value
        def authorizationCode = URLDecoder.decode(redirectUrl.substring(redirectUrl.indexOf("code=") + 5, redirectUrl.indexOf("&", redirectUrl.indexOf("code="))), "UTF-8")

        context.put(ContextKeys.authorizationCode, authorizationCode)
    }

    @Step(description = "Get login page (PKCE)")
    @CircuitBreaker
    void getLoginPagePkce(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def state = RandomStringUtils.randomAlphanumeric(5)
        // the SHA-256 of totally_random_plain
        def codeChallenge = "17f40d40a02cc59818931d1ffb2415c75357977ee43719a8ef83fa9f807e262b"
        def url = String.format("/oidc/e2e/auth?client_id=%s&scope=oidc&" +
                "response_type=code&" +
                "redirect_uri=http://localhost:8080/handler&state=%s&code_challenge=%s&code_challenge_method=%s",
                app.id, state, codeChallenge, "S256")

        def response = given()
                .header(Headers.anonymous, 1)
                .when()
                .redirects().follow(false)
                .get(url)
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 302)

        def redirectUrl = response.header(Headers.httpLocation)
        def regex = ".*/oidc/e2e/login\\?redirect_uri=http://localhost:8080/handler&token=.+"

        assert redirectUrl.matches(regex) : "Redirect URL '" + redirectUrl + "' doesn't match the expected regex"

        def token = redirectUrl.substring(redirectUrl.indexOf("token=") + 6)

        assert token != null : "Token in URL was null"

        context.put(ContextKeys.authorizationCodeRequestToken, token)

        // navigate to the login page

        def loginPageResponse = given()
                .header(Headers.anonymous, 1)
                .when()
                .redirects().follow(false)
                .get(redirectUrl)
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(loginPageResponse, 200)

        def csrfToken = loginPageResponse.cookie("CSRF-TOKEN")

        context.put(ContextKeys.csrfToken, csrfToken)
    }

    @Step(description = "Get authorization code (PKCE)")
    @CircuitBreaker
    void getAuthorizationCodePkce(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def identifiers = (List) context.global().get(ContextKeys.accountIdentifiers)
        def password = context.global().get(ContextKeys.accountPassword)
        def token = context.get(ContextKeys.authorizationCodeRequestToken)
        def csrfToken = context.get(ContextKeys.csrfToken)

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .header("X-CSRF-TOKEN", csrfToken)
                .header(Headers.contentType, "application/json")
                .body(JsonOutput.toJson([
                        clientId    : app.id.toString(),
                        requestToken: token,
                        redirectUri : "http://localhost:8080/handler",
                        identifier  : identifiers[0].identifier,
                        password    : password
                ]))
                .when()
                .post("/oidc/{domain}/auth")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 302)

        def redirectUrl = response.header(Headers.httpLocation)
        def regex = "http://localhost:8080/handler\\?code=.+&state=.+"

        assert redirectUrl.matches(regex) : "Redirect URL '" + redirectUrl + "' doesn't match the expected regex"

        // the server URL-encodes the base64 code in the Location header; decode it
        // so rest-assured's form encoding produces the original token value
        def authorizationCode = URLDecoder.decode(redirectUrl.substring(redirectUrl.indexOf("code=") + 5, redirectUrl.indexOf("&", redirectUrl.indexOf("code="))), "UTF-8")

        context.put(ContextKeys.authorizationCode, authorizationCode)
    }

    @Step(description = "Exchange authorization code")
    @CircuitBreaker
    void exchangeAuthorizationCode(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def authorizationCode = context.get(ContextKeys.authorizationCode)
        def apiKey = context.get(ContextKeys.key)

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .formParam("grant_type", "authorization_code")
                .formParam("code", authorizationCode)
                .formParam("client_id", (String) app.id)
                .formParam("client_secret", apiKey)
                .when()
                .post("/oidc/{domain}/token")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 200)

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.access_token != null : "access_token field wasn't set"
        assert parsed.refresh_token != null : "refresh_token field wasn't set"
        assert parsed.id_token != null : "id_token field wasn't set"
        assert parsed.expires_in != null : "expires_in field wasn't set"

        Logger.get().info("Generated access token successfully {}", parsed)

        context.put(ContextKeys.token, parsed.access_token)
        context.put(ContextKeys.refreshToken, parsed.refresh_token)
    }

    @Step(description = "Exchange authorization code (PKCE)")
    @CircuitBreaker
    void exchangeAuthorizationCodePkce(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def authorizationCode = context.get(ContextKeys.authorizationCode)
        def codeVerifier = "totally_random_plain"

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .formParam("grant_type", "authorization_code")
                .formParam("code", authorizationCode)
                .formParam("client_id", (String) app.id)
                .formParam("code_verifier", codeVerifier)
                .when()
                .post("/oidc/{domain}/token")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 200)

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.access_token != null : "access_token field wasn't set"
        assert parsed.refresh_token != null : "refresh_token field wasn't set"
        assert parsed.id_token != null : "id_token field wasn't set"
        assert parsed.expires_in != null : "expires_in field wasn't set"

        Logger.get().info("Generated access token successfully {}", parsed)

        context.put(ContextKeys.token, parsed.access_token)
        context.put(ContextKeys.refreshToken, parsed.refresh_token)
    }

    @Step(description = "Exchange authorization code (PKCE) invalid verifier")
    @CircuitBreaker
    void exchangeAuthorizationCodePkceInvalidVerifier(ScenarioContext context) {
        def app = context.get(ContextKeys.app)
        def authorizationCode = context.get(ContextKeys.authorizationCode)
        def codeVerifier = "wrong"

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .formParam("grant_type", "authorization_code")
                .formParam("code", authorizationCode)
                .formParam("client_id", (String) app.id)
                .formParam("code_verifier", codeVerifier)
                .when()
                .post("/oidc/{domain}/token")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 400)

        def parsed = Json.slurper.parseText(response.body().asString())

        assert parsed.error == "AT.039" : "Wrong error code (" + parsed.code + ")"
    }

    @Step(name = "Refresh token")
    void refresh(ScenarioContext context) {
        def refreshToken = context.get(ContextKeys.refreshToken)
        def app = context.get(ContextKeys.app)
        def apiKey = context.get(ContextKeys.key)

        def response = given()
                .pathParam("domain", "e2e")
                .header(Headers.anonymous, 1)
                .formParam("grant_type", "refresh_token")
                .formParam("refresh_token", refreshToken)
                .formParam("client_id", (String) app.id)
                .formParam("client_secret", apiKey)
                .when()
                .post("/oidc/{domain}/token")
                .then()
                .extract()

        ResponseAssertions.assertStatusCode(response, 200)

        def parsed = Json.slurper.parseText(response.body().asString())

        Logger.get().info("Refreshed access token successfully {}", parsed.token)

        context.put(ContextKeys.token, parsed.token)
        context.put(ContextKeys.oldRefreshToken, refreshToken)
        context.put(ContextKeys.refreshToken, parsed.refreshToken)
    }
}
