import Coil
import CoilCore
import Testing

@Test func addFetcherFactories() {
    let entries = Coil.ImageLoader.shared.loader.components.fetcherFactories
    #expect(!entries.isEmpty)
    var calls = 0
    let registry = ComponentRegistry.Builder().addFetcherFactories {
        calls += 1
        return entries
    }.build()

    #expect(calls == 0)
    #expect(registry.fetcherFactories == entries)
    #expect(registry.fetcherFactories.count == entries.count)
    #expect(calls == 1)
}

@Test func skipInvalidFetcherFactories() throws {
    let entries = Coil.ImageLoader.shared.loader.components.fetcherFactories
    let entry = try #require(entries.first)
    let registry = ComponentRegistry.Builder().addFetcherFactories {
        [
            entry.copy(first: nil, second: entry.second),
            entry.copy(first: entry.first, second: "wrong"),
            entry,
        ]
    }.build()

    #expect(registry.fetcherFactories == [entry])
}
