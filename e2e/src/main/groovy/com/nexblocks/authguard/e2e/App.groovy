
package com.nexblocks.authguard.e2e

import com.nexblocks.authguard.e2e.runner.TestsRunner

class App {

    static void main(String[] args) {
        TestsRunner.main([
            'com.nexblocks.authguard.e2e.suites.common',
            'com.nexblocks.authguard.e2e.suites.management',
            *args
        ] as String[])
    }
}
