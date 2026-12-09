/*
 * Copyright 2025 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.perftests.disaretrunstestsupport

import uk.gov.hmrc.perftests.disaretrunstestsupport.constant.AppConfig.ggSignInUrl

import java.net.URI
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.Duration
import java.util.UUID
import java.util.concurrent.{CompletableFuture, ExecutionException}

object LoginRequest {

  private val bearerTokenPattern  = "(?i)^Bearer\\s+\\S+$".r
  private val zReferencesPerAgent = 250 // Staging Auth normally caches up to 500 delegated enrolments per session.
  private val concurrentLogins    = 5

  private val httpClient = HttpClient
    .newBuilder()
    .connectTimeout(Duration.ofSeconds(10))
    .build()

  def createAuthenticatedReferences(zReferences: Seq[String]): Vector[Map[String, String]] =
    try
      zReferences
        .grouped(zReferencesPerAgent)
        .grouped(concurrentLogins)
        .flatMap { batches =>
          val pending = batches.map(references => references -> login(references))
          pending.flatMap { case (references, loginResult) =>
            val bearerToken = loginResult.get()
            references.map(zReference => Map("zRef" -> zReference, "bearerToken" -> bearerToken))
          }
        }
        .toVector
    catch {
      case exception: InterruptedException =>
        Thread.currentThread().interrupt()
        throw new IllegalStateException("Bearer-token login setup was interrupted", exception)
      case exception: ExecutionException   =>
        throw new IllegalStateException("Bearer-token login setup failed", exception.getCause)
    }

  private def login(zReferences: Seq[String]): CompletableFuture[String] = {
    val request = HttpRequest
      .newBuilder(URI.create(ggSignInUrl))
      .timeout(Duration.ofSeconds(30))
      .header("Content-Type", "application/json")
      .POST(BodyPublishers.ofString(authRequestPayload(zReferences)))
      .build()

    httpClient.sendAsync(request, BodyHandlers.ofString()).thenApply(readBearerToken)
  }

  private def readBearerToken(response: HttpResponse[String]): String = {
    if (response.statusCode() != 201)
      throw new IllegalStateException(
        s"Bearer-token login setup failed: status=${response.statusCode()}, body=${response.body()}"
      )

    val bearerToken = response.headers().firstValue("Authorization").orElse("")
    if (!bearerTokenPattern.matches(bearerToken))
      throw new IllegalStateException(
        "Bearer-token login setup failed: response did not contain a valid Authorization Bearer header"
      )

    bearerToken
  }

  private def authRequestPayload(zReferences: Seq[String]): String = {
    val delegatedEnrolments = zReferences
      .map { reference =>
        s"""{"key":"HMRC-DISA-ORG","identifiers":[{"key":"ZREF","value":"$reference"}],"delegatedAuthRule":"disa-auth"}"""
      }
      .mkString(",")

    s"""{
  "affinityGroup": "Agent",
  "credId": "disa-returns-test-support-perf-${UUID.randomUUID()}",
  "credentialStrength": "strong",
  "excludeGnapToken": true,
  "enrolments": [
    {
      "key": "HMRC-AS-AGENT",
      "identifiers": [{
        "key": "AgentReferenceNumber",
        "value": "TARN0${zReferences.head.tail}"
      }],
      "state": "Activated"
    }
  ],
  "delegatedEnrolments": [$delegatedEnrolments]
}"""
  }
}
