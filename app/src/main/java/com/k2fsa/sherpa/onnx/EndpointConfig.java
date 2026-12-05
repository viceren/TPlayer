package com.k2fsa.sherpa.onnx;

import kotlin.jvm.internal.DefaultConstructorMarker;

/* JADX INFO: compiled from: r8-map-id-d6aedc32487e4960a1f37596a14413d4c3dd87ad10c3812ae5063d9f3528a9b8 */
/* JADX INFO: loaded from: classes2.dex */
public final /* data */ class EndpointConfig {
    private EndpointRule rule1;
    private EndpointRule rule2;
    private EndpointRule rule3;



    /* JADX INFO: renamed from: component1, reason: from getter */
    public final EndpointRule getRule1() {
        return this.rule1;
    }

    /* JADX INFO: renamed from: component2, reason: from getter */
    public final EndpointRule getRule2() {
        return this.rule2;
    }

    /* JADX INFO: renamed from: component3, reason: from getter */
    public final EndpointRule getRule3() {
        return this.rule3;
    }

    public final EndpointConfig copy(EndpointRule rule1, EndpointRule rule2, EndpointRule rule3) {
        rule1.getClass();
        rule2.getClass();
        rule3.getClass();
        return new EndpointConfig(rule1, rule2, rule3);
    }






    public final void setRule1(EndpointRule endpointRule) {
        endpointRule.getClass();
        this.rule1 = endpointRule;
    }

    public final void setRule2(EndpointRule endpointRule) {
        endpointRule.getClass();
        this.rule2 = endpointRule;
    }

    public final void setRule3(EndpointRule endpointRule) {
        endpointRule.getClass();
        this.rule3 = endpointRule;
    }


    public EndpointConfig(EndpointRule endpointRule, EndpointRule endpointRule2, EndpointRule endpointRule3) {
        endpointRule.getClass();
        endpointRule2.getClass();
        endpointRule3.getClass();
        this.rule1 = endpointRule;
        this.rule2 = endpointRule2;
        this.rule3 = endpointRule3;
    }

    public EndpointConfig() {
        this(null, null, null);
    }
}
