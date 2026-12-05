package com.mediqueue.Service;

import com.mediqueue.entity.Priority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WaitTimeEstimationServiceTest {

    // Plain object, no mocks: this class needs nothing injected
    private final WaitTimeEstimationService service = new WaitTimeEstimationService();

    @Test
    void noHistoryAtAll_usesConfiguredAverage() {
        assertEquals(10, service.learnedConsultationMinutes(10, null));
    }

    @Test
    void tooFewSamples_usesConfiguredAverage() {
        // max = 30 → both 0s dropped, 12 kept → only 1 sample (< 3) → fallback
        assertEquals(10, service.learnedConsultationMinutes(10, List.of(0, 0, 12)));
    }

    @Test
    void exactlyThreeSamples_learns(){
        assertEquals(20,service.learnedConsultationMinutes(10,List.of(20,20,20)));
    }

    @Test
    void twoSamples_fallsBack(){
        assertEquals(10,service.learnedConsultationMinutes(10,List.of(20,20)));
    }

    @Test
    void valueExactlyThreeTimesAverage_isKept(){
        assertEquals(30,service.learnedConsultationMinutes(10,List.of(30,30,30)));
    }

    @Test
    void valueAboveThreeTimesAverage_isIgnored(){
        assertEquals(10,service.learnedConsultationMinutes(10,List.of(31,20,20)));
    }

    @ParameterizedTest
    @ValueSource(strings={
            "chest pain",
            "ChestPain",
            "chest-pain since morning",
            "SEVERE BLEEDING",
            "I can’t breathe",
            "Difficulty In Breathing",
            "Heavy Bleeding from legs",
            "difficulty in breathing",
            "heavy bleeding"
    })
    void emergencySymptoms_inAnySpelling_areEmergency(String symptoms) {
        assertEquals(Priority.EMERGENCY, service.classifyPriority(symptoms));
    }

    @ParameterizedTest
    @ValueSource(strings={
            "HeadAche",
            "Cold",
            "Fever",
            "Sweaty legs and hands",
            "Cough"
    })
    void ordinarySymptoms_areNormal(String symptoms){
        assertEquals(Priority.NORMAL,service.classifyPriority(symptoms));
    }

    @Test
    void noSymptoms_isNormal() {
        assertEquals(Priority.NORMAL, service.classifyPriority(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pain in chest and right arm",      // the Day 27 bug
            "pains in my chest since morning",
            "bleeding is very heavy",
            "trouble breathing at night",
            "unable to breathe properly",
            "lost consciousness briefly"
    })
    void emergencyInAnyWordOrder_isEmergency(String symptoms) {
        assertEquals(Priority.EMERGENCY, service.classifyPriority(symptoms));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Pain in knee",           // pain, but not chest
            "Chest congestion",       // chest, but not pain
            "Bleeding gums"           // bleeding, but not severe/heavy
    })
    void halfAMatch_staysNormal(String symptoms) {
        assertEquals(Priority.NORMAL, service.classifyPriority(symptoms));
    }

    @Test
    void anyRedFlag_isEmergency_evenWithMildText() {
        assertEquals(Priority.EMERGENCY, service.classifyPriority("routine check-up",
                java.util.Set.of(com.mediqueue.entity.RedFlag.HEAVY_BLEEDING)));
    }

    @Test
    void noRedFlags_fallsBackToTextRule() {
        assertEquals(Priority.NORMAL, service.classifyPriority("mild cough", java.util.Set.of()));
        assertEquals(Priority.NORMAL, service.classifyPriority("mild cough", null));
    }

    @Test
    void severePainAnywhere_isEmergency() {
        // the case found while testing the live site
        assertEquals(Priority.EMERGENCY, service.classifyPriority("severe pain in the uterus"));
    }
}