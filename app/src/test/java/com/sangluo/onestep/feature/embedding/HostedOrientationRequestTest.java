package com.sangluo.onestep.feature.embedding;

import android.content.pm.ActivityInfo;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HostedOrientationRequestTest {
    @Test
    public void classifiesLandscapeRequests() {
        assertEquals(HostedOrientationRequest.KIND_LANDSCAPE,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        assertEquals(HostedOrientationRequest.KIND_LANDSCAPE,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE));
        assertEquals(HostedOrientationRequest.KIND_LANDSCAPE,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE));
        assertEquals(HostedOrientationRequest.KIND_LANDSCAPE,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE));
    }

    @Test
    public void classifiesPortraitRequests() {
        assertEquals(HostedOrientationRequest.KIND_PORTRAIT,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
        assertEquals(HostedOrientationRequest.KIND_PORTRAIT,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT));
        assertEquals(HostedOrientationRequest.KIND_PORTRAIT,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT));
        assertEquals(HostedOrientationRequest.KIND_PORTRAIT,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT));
    }

    @Test
    public void classifiesExitFullscreenRequests() {
        assertEquals(HostedOrientationRequest.KIND_EXIT_FULLSCREEN,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        assertEquals(HostedOrientationRequest.KIND_EXIT_FULLSCREEN,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR));
        assertEquals(HostedOrientationRequest.KIND_EXIT_FULLSCREEN,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR));
        assertEquals(HostedOrientationRequest.KIND_EXIT_FULLSCREEN,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_NOSENSOR));
    }

    @Test
    public void ignoresLockedAndUnknownRequests() {
        assertEquals(HostedOrientationRequest.KIND_NONE,
                HostedOrientationRequest.classify(
                        ActivityInfo.SCREEN_ORIENTATION_LOCKED));
        assertEquals(HostedOrientationRequest.KIND_NONE,
                HostedOrientationRequest.classify(42));
    }
}
