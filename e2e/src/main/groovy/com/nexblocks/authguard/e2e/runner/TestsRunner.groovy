package com.nexblocks.authguard.e2e.runner

import org.scenario.definitions.Report
import org.scenario.definitions.Scenario
import org.scenario.definitions.StepReport
import org.scenario.definitions.Suite
import org.scenario.discovery.ScenarioDiscovery
import org.scenario.discovery.SuiteDiscovery
import org.scenario.runners.SuiteRunner

import java.util.stream.Stream

/**
 * A runner similar to {@link org.scenario.runners.DefaultTestsRunner} but with
 * two differences:
 *
 *  1. It accepts an optional list of scenario classes via -t/--tests. Only the
 *     scenarios defined by those classes will run; the suites' hooks and
 *     execution contexts are kept intact.
 *  2. It doesn't throw an exception on test failures. Instead it exits with
 *     status 1.
 *
 * Usage:
 *   TestsRunner [-t class[,class...]] <package> [<package>...]
 *
 * Selectors can be fully qualified class names or simple names of classes in
 * the scanned packages. A selector which doesn't resolve to a class, resolves
 * to a class with no scenarios, or resolves to a class whose scenarios are not
 * part of any discovered suite is reported and the runner exits with 1.
 *
 * The classes listed in REQUIRED_SCENARIOS always run, before any other
 * scenario, regardless of the filters passed in.
 */
final class TestsRunner {
    private static final List<String> REQUIRED_SCENARIOS = [
            'com.nexblocks.authguard.e2e.suites.common.CreateAccount',
            'com.nexblocks.authguard.e2e.suites.common.CreateApplication'
    ]

    private TestsRunner() {}

    static void main(String[] args) {
        System.exit(run(args))
    }

    static int run(final String[] args) {
        println(args)
        final List<String> packages = []
        final List<String> selectors = []

        if (!parseArgs(args, packages, selectors) || packages.isEmpty()) {
            usage()
            return 1
        }

        final List<Suite> suites = new SuiteDiscovery().discover(*packages)

        // required scenarios are prepended to the user-supplied filters so
        // they always run first, regardless of the filters
        final Map<String, Set<String>> requiredScenarios = scenarioNamesBySelector(REQUIRED_SCENARIOS, packages)
        final List<String> requiredNames = requiredScenarios.values().flatten()

        final Map<String, Set<String>> selectorScenarios = scenarioNamesBySelector(selectors, packages)
        final Set<String> selectedNames = selectors.isEmpty()
                ? null
                : selectorScenarios.values().flatten() as Set<String>

        final List<Suite> suitesToRun = suites
                .collect { filterSuite(it, requiredNames, selectedNames) }
                .findAll { it != null }

        final List<String> unmatchedRequired = unmatchedSelectors(requiredScenarios, suitesToRun)
        final List<String> unmatched = unmatchedSelectors(selectorScenarios, suitesToRun)
        if (!unmatchedRequired.isEmpty() || !unmatched.isEmpty()) {
            unmatchedRequired.each { System.err.println("Required scenario class '${it}' matched no scenarios in any discovered suite") }
            unmatched.each { System.err.println("Selector '${it}' matched no scenarios in any discovered suite") }
            return 1
        }

        if (suitesToRun.isEmpty()) {
            System.err.println("No suites were discovered to run")
            return 1
        }

        final List<StepReport> stepReports = suitesToRun.collectMany { suite ->
            new SuiteRunner().run(suite).asList()
        }

        return new Report(stepReports).containsFailures() ? 1 : 0
    }

    private static void usage() {
        System.err.println('Usage: TestsRunner [-t class[,class...]] <package> [<package>...]')
    }

    private static boolean parseArgs(final String[] args, final List<String> packages,
                                     final List<String> selectors) {
        for (int i = 0; i < args.length; i++) {
            final String arg = args[i]

            if (arg == '-t' || arg == '--tests') {
                if (i + 1 >= args.length) {
                    System.err.println("Option ${arg} requires a value")
                    return false
                }
                selectors.addAll(splitSelectors(args[++i]))
            } else if (arg.startsWith('--tests=') || arg.startsWith('-t=')) {
                selectors.addAll(splitSelectors(arg.substring(arg.indexOf('=') + 1)))
            } else {
                packages.add(arg)
            }
        }

        return true
    }

    private static List<String> splitSelectors(final String value) {
        return value.split(',')
                .collect { it.trim() }
                .findAll { !it.isEmpty() }
    }

    /**
     * Resolves each selector to a class and discovers the names of the
     * scenarios it defines. Selectors which can't be resolved map to an
     * empty set so that they're reported as unmatched later.
     */
    private static Map<String, Set<String>> scenarioNamesBySelector(final List<String> selectors,
                                                                    final List<String> packages) {
        final ScenarioDiscovery discovery = new ScenarioDiscovery()
        final Map<String, Set<String>> result = new LinkedHashMap<>()

        selectors.each { selector ->
            final Class<?> clazz = resolveClass(selector, packages)
            Set<String> names = Collections.emptySet()

            if (clazz != null) {
                try {
                    names = discovery.discover(clazz.getDeclaredConstructor().newInstance())
                            .collect { it.name() } as Set
                } catch (final Exception ignored) {
                    // leave names empty; the selector will be reported as unmatched
                }
            }

            result[selector] = names
        }

        return result
    }

    /**
     * Resolves a selector to a class: first as a fully qualified name, then
     * as a simple name within each of the scanned packages.
     */
    private static Class<?> resolveClass(final String selector, final List<String> packages) {
        Class<?> clazz = tryForName(selector)
        if (clazz != null) {
            return clazz
        }

        for (final String pkg : packages) {
            clazz = tryForName(pkg + '.' + selector)
            if (clazz != null) {
                return clazz
            }
        }

        return null
    }

    private static Class<?> tryForName(final String name) {
        try {
            return Class.forName(name)
        } catch (final ClassNotFoundException | NoClassDefFoundError ignored) {
            return null
        }
    }

    /**
     * Moves the required scenarios (in the order given by requiredOrder) to
     * the front of the suite, and - when selectedNames is not null - keeps
     * only the scenarios which were selected, in addition to the required
     * ones. A suite which ends up with no scenarios maps to null so it can
     * be skipped entirely.
     */
    private static Suite filterSuite(final Suite suite, final List<String> requiredOrder,
                                     final Set<String> selectedNames) {
        final List<Scenario> required = requiredOrder.collectMany { name ->
            suite.scenarios().findAll { it.name() == name }
        }
        final Set<String> requiredPresent = required.collect { it.name() } as Set

        final List<Scenario> rest = suite.scenarios().findAll { scenario ->
            !(scenario.name() in requiredPresent) &&
                    (selectedNames == null || scenario.name() in selectedNames)
        }

        final List<Scenario> scenarios = required + rest
        if (scenarios.isEmpty()) {
            return null
        }
        if (scenarios == suite.scenarios()) {
            return suite
        }

        return new Suite(suite.name(), suite.description(), suite.hooks(),
                scenarios, suite.executionContext())
    }

    private static List<String> unmatchedSelectors(final Map<String, Set<String>> selectorScenarios,
                                                   final List<Suite> suitesToRun) {
        final Set<String> matchedNames = suitesToRun
                .collectMany { it.scenarios().collect { it.name() } } as Set

        return selectorScenarios
                .findAll { selector, names -> Collections.disjoint(names, matchedNames) }
                .keySet() as List<String>
    }
}
