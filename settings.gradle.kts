rootProject.name = "lab-measurement-service"

// Four modules, one direction of dependency: client and service both depend on domain, never on
// each other. Anything the two sides must agree on lives in domain, so it is compiled once.
//
// `e2e` is the deliberate exception: the only way to test that the client talks to the service is to have
// both, and writing that test inside `client` would mean `client` depends on `service`. It holds tests and no
// production code, so nothing can depend on it.
include("domain", "service", "client", "e2e")