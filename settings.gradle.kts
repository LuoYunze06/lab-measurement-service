rootProject.name = "lab-measurement-service"

// Five modules, one direction of dependency: client and service both depend on domain, never on
// each other. Anything the two sides must agree on lives in domain, so it is compiled once.
//
// `e2e` is the deliberate exception: the only way to test that the client talks to the service is to have
// both, and writing that test inside `client` would mean `client` depends on `service`. It holds tests and no
// production code, so nothing can depend on it.
//
// `benchmark` is not part of the delivered system at all: it talks to H2 directly, is not in any distribution
// and nothing depends on it. It is the instrument Day 6's performance claim is measured with.
include("domain", "service", "client", "e2e", "benchmark")