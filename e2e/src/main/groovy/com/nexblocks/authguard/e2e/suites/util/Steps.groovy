package com.nexblocks.authguard.e2e.suites.util

import org.codehaus.groovy.runtime.MethodClosure

final class Steps {
    static String method(MethodClosure reference) {
        return reference.method
    }
}
