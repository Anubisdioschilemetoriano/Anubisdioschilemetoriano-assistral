package org.anubisblack.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CalculatorTest {
    private fun ok(expr: String) = (Calculator.evaluate(expr) as Calculator.Outcome.Value).value
    private fun fails(expr: String): String =
        (Calculator.evaluate(expr) as? Calculator.Outcome.Failure)?.message
            ?: throw AssertionError("'$expr' debía fallar y devolvió ${Calculator.evaluate(expr)}")

    @Test fun espaciosNoRompenElCalculo() {          // bug original: "2 + 3" devolvía 2
        assertEquals(5.0, ok("2 + 3"))
        assertEquals(14.0, ok("  2 +  3 * 4 "))
    }
    @Test fun precedenciaYParentesis() {
        assertEquals(14.0, ok("2+3*4"))
        assertEquals(20.0, ok("(2+3)*4"))
        assertEquals(9.0, ok("(1+2)*3"))
    }
    @Test fun signoUnario() {                         // bug original: "2*-3" daba -3
        assertEquals(-6.0, ok("2*-3"))
        assertEquals(-6.0, ok("-2*3"))
        assertEquals(5.0, ok("2--3"))
        assertEquals(3.0, ok("+3"))
        assertEquals(-4.0, ok("-(1+3)"))
    }
    @Test fun decimales() {
        assertEquals(2.5, ok("10/4"))
        assertEquals(0.5, ok(".5"))
        assertEquals("2.5", Calculator.evaluateToText("10/4"))
        assertEquals("0.333333", Calculator.evaluateToText("1/3"))
        assertEquals("4", Calculator.evaluateToText("2+2"))
    }
    @Test fun divisionEntreCeroEsError() {
        assertTrue(fails("1/0").contains("cero"))
        assertTrue(fails("5/(2-2)").contains("cero"))
    }
    @Test fun entradasInvalidasDanError() {
        fails(""); fails("   "); fails("2 +"); fails("(1+2"); fails("1+2)"); fails("abc"); fails(".")
        fails("1.2.3"); fails("2 3"); fails("2**3"); fails("1e5")
    }
    @Test fun basuraAlFinalNoSeIgnora() {             // bug original: ignoraba el resto
        assertTrue(fails("2 3").contains("inesperado"))
    }
    @Test fun anidacionExcesivaYLongitud() {
        fails("(".repeat(100) + "1" + ")".repeat(100))
        fails("1+".repeat(300) + "1")
        assertEquals(1.0, ok("(".repeat(10) + "1" + ")".repeat(10)))
    }
    @Test fun resultadosGrandesYFormato() {
        assertEquals("0", Calculator.format(-0.0))
        assertEquals("1000000", Calculator.format(1e6))
        assertTrue(Calculator.format(1e20).startsWith("1.000000e+"))
        assertEquals("error: división entre cero", Calculator.evaluateToText("1/0"))
    }
}
