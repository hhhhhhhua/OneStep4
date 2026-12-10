package com.sangluo.onestep;

interface IEscCallback {
    void onEscPressed(String key_type);

    /** A key or modifier was released; key_type is the canonical name (e.g. LALT). */
    void onKeyReleased(String key_type);
}