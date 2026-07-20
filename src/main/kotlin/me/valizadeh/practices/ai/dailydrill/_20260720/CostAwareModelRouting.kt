package me.valizadeh.practices.ai.dailydrill._20260720

import java.math.BigDecimal
import java.math.RoundingMode

/* Test Cases

1. CLASSIFICATION, 2,000 tokens, LOW risk, ambiguity 0.10
2. PLANNING, 8,000 tokens, MEDIUM risk, ambiguity 0.60
3. DECISION, 15,000 tokens, HIGH risk, ambiguity 0.80
4. EXTRACTION, 20,000 tokens, LOW risk, ambiguity 0.20

For each case:
- selected route
- estimated cost
- reason codes
*/

fun main() {
    val testCases = listOf(
        AgentRequest(
            requestId = "1",
            taskType = TaskType.CLASSIFICATION,
            inputTokensEstimate = 2000,
            requiresMultipleTools = false,
            riskLevel = RiskLevel.LOW,
            ambiguityScore = 0.10
        ),
        AgentRequest(
            requestId = "2",
            taskType = TaskType.PLANNING,
            inputTokensEstimate = 8000,
            requiresMultipleTools = true,
            riskLevel = RiskLevel.MEDIUM,
            ambiguityScore = 0.60
        ),
        AgentRequest(
            requestId = "3",
            taskType = TaskType.DECISION,
            inputTokensEstimate = 15000,
            requiresMultipleTools = true,
            riskLevel = RiskLevel.HIGH,
            ambiguityScore = 0.80
        ),
        AgentRequest(
            requestId = "4",
            taskType = TaskType.EXTRACTION,
            inputTokensEstimate = 20000,
            requiresMultipleTools = false,
            riskLevel = RiskLevel.LOW,
            ambiguityScore = 0.20
        ),
        AgentRequest(
            requestId = "5",
            taskType = TaskType.CLASSIFICATION,
            inputTokensEstimate = 5_000,
            requiresMultipleTools = true,
            riskLevel = RiskLevel.MEDIUM,
            ambiguityScore = 0.20
        ),
        AgentRequest(
            requestId = "6",
            taskType = TaskType.TOOL_SELECTION,
            inputTokensEstimate = 200,
            requiresMultipleTools = false,
            riskLevel = RiskLevel.LOW,
            ambiguityScore = 0.05
        )
    )
    testCases.forEach(
        {
            val route = route(it)

            println(
                """
                    - selected route: ${route.executionRoute}
                    - estimated cost: ${route.estimatedCostUsd}
                    - reason codes: ${route.reasonCodes}
                """.trimIndent()
            )
            println()
        }
    )


}

/*
FAST
- Low cost
- Low latency
- Suitable for extraction, classification, and simple tool selection

ADVANCED
- Higher cost
- Higher latency
- Suitable for ambiguous reasoning, multi-step planning, and high-risk decisions
*/
enum class ModelTier {
    FAST,
    ADVANCED
}

data class AgentRequest(
    val requestId: String,
    val taskType: TaskType,
    val inputTokensEstimate: Int,
    val requiresMultipleTools: Boolean,
    val riskLevel: RiskLevel,
    val ambiguityScore: Double
)

enum class TaskType {
    EXTRACTION,
    CLASSIFICATION,
    TOOL_SELECTION,
    PLANNING,
    DECISION
}

enum class RiskLevel {
    LOW,
    MEDIUM,
    HIGH
}

/* DETERMINISTIC RULES

Use ADVANCED when:
- riskLevel is HIGH
- taskType is PLANNING
- ambiguityScore >= 0.70
- multiple tools are required and risk is not LOW

Use FAST otherwise.
*/

/* BUDGET GUARD

- Maximum estimated cost per request: $0.05
- If ADVANCED would exceed the budget, route to human review.
- Do not silently downgrade a high-risk request to FAST.
*/

enum class ExecutionRoute {
    FAST_MODEL,
    ADVANCED_MODEL,
    HUMAN_REVIEW
}

/* PRICING RULES

FAST:     $0.20 per 1,000,000 input tokens
ADVANCED: $5.00 per 1,000,000 input tokens

estimatedCost =
    inputTokensEstimate / 1,000,000
    × pricePerMillionTokens
*/

data class ModelRoutingDecision(
    val modelTier: ModelTier,
    val reasonCodes: Set<ReasonCode>,
    val estimatedCostUsd: BigDecimal
)

enum class ReasonCode {
    FAST_MODEL_SUFFICIENT,
    HIGH_RISK,
    PLANNING_TASK,
    HIGH_AMBIGUITY,
    MULTIPLE_TOOLS_REQUIRED,
    EXCEED_MAX_COST_PER_REQUEST
}

data class ModelTierResult(val modelTier: ModelTier, val reasonCodes: Set<ReasonCode>)

private fun modelTier(request: AgentRequest): ModelTierResult {
    val reasonCodes = mutableSetOf<ReasonCode>()

    if (request.riskLevel == RiskLevel.HIGH) reasonCodes.add(ReasonCode.HIGH_RISK)
    if (request.taskType == TaskType.PLANNING) reasonCodes.add(ReasonCode.PLANNING_TASK)
    if (request.ambiguityScore >= 0.7) reasonCodes.add(ReasonCode.HIGH_AMBIGUITY)
    if (request.requiresMultipleTools && request.riskLevel != RiskLevel.LOW) {
        reasonCodes.add(ReasonCode.MULTIPLE_TOOLS_REQUIRED)
    }

    val modelTier = if (reasonCodes.isEmpty()) ModelTier.FAST else ModelTier.ADVANCED

    if (modelTier == ModelTier.FAST) {
        reasonCodes.add(ReasonCode.FAST_MODEL_SUFFICIENT)
    }

    return ModelTierResult(modelTier = modelTier, reasonCodes = reasonCodes)
}

val FAST_PRICE = BigDecimal("0.20")
val ADVANCED_PRICE = BigDecimal("5.00")

fun estimateCost(request: AgentRequest, modelTier: ModelTier): BigDecimal {

    val estimatedCost =
        (BigDecimal(request.inputTokensEstimate).divide(
            BigDecimal("1000000.00"),
            10,
            RoundingMode.FLOOR
        ) * when (modelTier) {
            ModelTier.FAST -> FAST_PRICE
            ModelTier.ADVANCED -> ADVANCED_PRICE
        }).stripTrailingZeros()
    return estimatedCost
}

val MAX_ESTIMATED_COST_PER_REQUEST = BigDecimal("0.05")

data class BudgetGuardResult(val executionRoute: ExecutionRoute, val reasonCode: Set<ReasonCode>)

fun budgetGuard(
    decidedRouteModel: ModelRoutingDecision
): BudgetGuardResult {
    if (decidedRouteModel.estimatedCostUsd > MAX_ESTIMATED_COST_PER_REQUEST) {
        val reasonCodes = mutableSetOf<ReasonCode>()
        reasonCodes.addAll(decidedRouteModel.reasonCodes)
        reasonCodes.add(ReasonCode.EXCEED_MAX_COST_PER_REQUEST)
        return BudgetGuardResult(
            ExecutionRoute.HUMAN_REVIEW,
            reasonCodes
        )
    } else {
        return when (decidedRouteModel.modelTier) {
            ModelTier.FAST -> {
                BudgetGuardResult(ExecutionRoute.FAST_MODEL, decidedRouteModel.reasonCodes)
            }
            ModelTier.ADVANCED -> {
                BudgetGuardResult(ExecutionRoute.ADVANCED_MODEL, decidedRouteModel.reasonCodes)
            }
        }
    }

}

data class RoutingResult(
    val executionRoute: ExecutionRoute,
    val reasonCodes: Set<ReasonCode>,
    val estimatedCostUsd: BigDecimal
)

fun route(request: AgentRequest): RoutingResult {
    val modelRoutingDecision = routeModel(request)

    val budgetGuard = budgetGuard(modelRoutingDecision)
    return RoutingResult(
        executionRoute = budgetGuard.executionRoute,
        reasonCodes = budgetGuard.reasonCode,
        estimatedCostUsd = modelRoutingDecision.estimatedCostUsd
    )
}

fun routeModel(request: AgentRequest): ModelRoutingDecision {

    val modelTier = modelTier(request)
    val estimatedCostUsd = estimateCost(request = request, modelTier = modelTier.modelTier)




    return ModelRoutingDecision(
        modelTier = modelTier.modelTier,
        reasonCodes = modelTier.reasonCodes,
        estimatedCostUsd = estimatedCostUsd
    )
}

