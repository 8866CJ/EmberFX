# Third-party notices

EmberFX itself is GPLv3 (see LICENSE). The app jar and the installer bundle the components below. Licenses are as declared by each upstream project; check the linked pages for the authoritative text and versions.

| Component | License | Upstream |
|---|---|---|
| WPILib (ntcore, wpiutil, wpinet, wpimath, wpilibj, hal, cscore, cameraserver, apriltag, epilogue, wpiunits) | BSD 3-Clause (see WPILib-License.md) | https://github.com/wpilibsuite/allwpilib |
| OpenCV (WPILib build, Java bindings and natives) | Apache-2.0 | https://opencv.org/license/ |
| OpenJFX / JavaFX 17 (javafx-base, -controls, -graphics) | GPLv2 with Classpath Exception | https://openjdk.org/projects/openjfx/ |
| Java runtime bundled by jpackage (OpenJDK) | GPLv2 with Classpath Exception | https://openjdk.org/legal/gplv2+ce.html |
| Jackson (core, annotations, databind) | Apache-2.0 | https://github.com/FasterXML/jackson |
| EJML (ejml-*) | Apache-2.0 | https://github.com/lessthanoptimal/ejml |
| Quickbuf runtime | Apache-2.0 | https://github.com/HebiRobotics/QuickBuffers |

The exact set comes from `gradlew dependencies --configuration runtimeClasspath`. Update this file when dependencies change.
