package app.nexus.messenger
import org.junit.Test
import org.junit.Assert.*

class PrimeModulesTest {
 @Test fun searchRanksExactFirst() {
  assertEquals("Документ", PrimeMemory.search("документ",listOf("Документы","Документ")).first().text)
  assertTrue(PrimeMemory.search(" ",listOf("test")).isEmpty())
 }
 @Test fun radarPrioritizesUrgency() {
  assertEquals("Срочно нужно проверить",PrimeRadar.scan(listOf("Как дела?","Срочно нужно проверить")).first().message)
 }
 @Test fun guardianWarnsAboutHttpAndShorteners() {
  assertTrue(PrimeGuardian.inspect("http://bit.ly/test").single().warnings.size >= 2)
  assertTrue(PrimeGuardian.inspect("https://example.org").single().warnings.isEmpty())
 }
}
