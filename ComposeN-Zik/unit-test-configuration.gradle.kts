tasks.withType<Test> {
    useJUnitPlatform()
    // Robolectric retains SDK sandboxes between classes. Recycle the worker
    // during the full suite and leave room for the heaviest Compose tests.
    maxHeapSize = "2g"
    forkEvery = 48
}
