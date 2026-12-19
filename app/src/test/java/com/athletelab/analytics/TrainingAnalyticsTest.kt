package com.athletelab.analytics

import org.junit.Assert.*
import org.junit.Test

class TrainingAnalyticsTest {
    @Test fun paceCalculation() { assertEquals(300.0, TrainingAnalytics.paceSecondsPerKm(10000.0,3000.0)!!,0.001) }
    @Test fun srpeLoad() { assertEquals(420.0, TrainingAnalytics.sRpeLoad(60.0,7),0.001) }
    @Test fun ctlAndAtlUpdate() { assertEquals(10.0,TrainingAnalytics.ctl(0.0,420.0),0.001); assertEquals(60.0,TrainingAnalytics.atl(0.0,420.0),0.001) }
    @Test fun riegelProjection() { assertTrue(TrainingAnalytics.riegelPrediction(1200.0,5000.0,10000.0)!! > 2400.0) }
    @Test fun invalidInputsReturnNull() { assertNull(TrainingAnalytics.paceSecondsPerKm(0.0,500.0)); assertNull(TrainingAnalytics.trimp(30.0,150.0,null,190.0)) }
}
