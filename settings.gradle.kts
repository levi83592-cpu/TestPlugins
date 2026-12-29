rootProject.name = "CloudstreamPlugins"

// Give the provider its own stable internal name while keeping the existing
// source directory intact.
include("OGMovies")
project(":OGMovies").projectDir = file("ExampleProvider")
