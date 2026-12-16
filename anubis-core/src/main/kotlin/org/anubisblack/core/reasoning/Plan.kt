package org.anubisblack.core.reasoning

data class PlanStep(val index: Int, val risk: String, val action: String, val verification: String)

data class Plan(val summary: String, val steps: List<PlanStep>, val source: String)
