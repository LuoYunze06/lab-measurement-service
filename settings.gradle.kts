rootProject.name = "lab-measurement-service"

// Three modules, one direction of dependency: client and service both depend on domain, never on
// each other. Anything the two sides must agree on lives in domain, so it is compiled once.
include("domain", "service", "client")
