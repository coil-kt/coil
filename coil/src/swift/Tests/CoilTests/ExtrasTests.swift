import CoilCore
import Testing

@Test func extrasBuilderFromMap() {
    let key = Extras.Key(default: "default")
    let extras = Extras.Builder(map: [key: "hello"]).build()
    #expect(extras[key] as? String == "hello")
}

@Test func copyAndUpdateExtras() {
    let key = Extras.Key(default: "default")
    let extras = Extras.Builder()._set(key: key, value: "test").build()
    let copy = Extras.Builder(extras: extras).build()
    #expect(copy[key] as? String == "test")

    let merged = Extras.Builder().setAll(extras: extras).build()
    #expect(merged[key] as? String == "test")

    let cleared = copy.newBuilder()._set(key: key, value: nil).build()
    #expect(cleared[key] == nil)
    #expect(copy[key] as? String == "test")
}
