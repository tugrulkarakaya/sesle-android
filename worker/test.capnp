using Workerd = import "/workerd/workerd.capnp";
# No network service. Every fetch goes to the local fake WebSocket endpoint.
const config :Workerd.Config = (
  services = [
    (name = "main", worker = (
      modules = [
        (name = "runtime.mjs", esModule = embed "runtime.mjs"),
        (name = "index.mjs", esModule = embed "index.mjs")
      ],
      compatibilityDate = "2025-09-01", globalOutbound = "mock")),
    (name = "mock", worker = (
      modules = [(name = "mock.mjs", esModule = embed "mock.mjs")],
      compatibilityDate = "2025-09-01", globalOutbound = "mock"))
  ]
);
