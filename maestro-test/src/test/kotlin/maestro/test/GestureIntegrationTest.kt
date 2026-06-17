package maestro.test

import kotlinx.coroutines.runBlocking
import maestro.Edge
import maestro.Maestro
import maestro.orchestra.DragAndDropCommand
import maestro.orchestra.EdgeSwipeCommand
import maestro.orchestra.ElementSelector
import maestro.orchestra.MaestroCommand
import maestro.orchestra.Orchestra
import maestro.orchestra.PinchCommand
import maestro.orchestra.PullToRefreshCommand
import maestro.orchestra.SwipeRowActionCommand
import maestro.test.drivers.FakeDriver
import maestro.test.drivers.FakeDriver.Event
import maestro.test.drivers.FakeLayoutElement
import maestro.test.drivers.FakeLayoutElement.Bounds
import maestro.test.drivers.FakeTimer
import maestro.utils.MaestroTimer
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class GestureIntegrationTest {

    private val fakeTimer = FakeTimer()

    @BeforeEach
    fun setUp() {
        MaestroTimer.setTimerFunc(fakeTimer.timer())
    }

    @Test
    fun `dragAndDrop drives a single-pointer gesture through Orchestra`() {
        // Given two findable elements
        val driver = driver {
            element {
                id = "source"
                text = "Source"
                bounds = Bounds(0, 0, 100, 100)
            }
            element {
                id = "target"
                text = "Target"
                bounds = Bounds(200, 200, 300, 300)
            }
        }

        // When
        Maestro(driver).use {
            runBlocking {
                orchestra(it).runFlow(
                    listOf(
                        MaestroCommand(
                            dragAndDropCommand = DragAndDropCommand(
                                from = ElementSelector(idRegex = "source"),
                                to = ElementSelector(idRegex = "target"),
                            )
                        )
                    )
                )
            }
        }

        // Then
        driver.assertAnyEvent { it is Event.PerformGesture && it.pointers.size == 1 }
    }

    @Test
    fun `pinch drives a gesture through Orchestra`() {
        // Given
        val driver = driver {
            element {
                id = "element_id"
                bounds = Bounds(0, 0, 200, 200)
            }
        }

        // When
        Maestro(driver).use {
            runBlocking {
                orchestra(it).runFlow(
                    listOf(
                        MaestroCommand(
                            pinchCommand = PinchCommand(
                                elementSelector = ElementSelector(idRegex = "element_id"),
                                out = false,
                                scale = 0.5,
                            )
                        )
                    )
                )
            }
        }

        // Then
        driver.assertAnyEvent { it is Event.PerformGesture }
    }

    @Test
    fun `pullToRefresh drives a gesture through Orchestra`() {
        // Given
        val driver = driver {
            element {
                id = "list"
                bounds = Bounds(0, 0, 400, 800)
            }
        }

        // When
        Maestro(driver).use {
            runBlocking {
                orchestra(it).runFlow(
                    listOf(
                        MaestroCommand(
                            pullToRefreshCommand = PullToRefreshCommand(
                                elementSelector = ElementSelector(idRegex = "list"),
                            )
                        )
                    )
                )
            }
        }

        // Then
        driver.assertAnyEvent { it is Event.PerformGesture }
    }

    @Test
    fun `swipeRowAction drives a gesture through Orchestra`() {
        // Given
        val driver = driver {
            element {
                id = "row"
                bounds = Bounds(0, 100, 400, 200)
            }
        }

        // When
        Maestro(driver).use {
            runBlocking {
                orchestra(it).runFlow(
                    listOf(
                        MaestroCommand(
                            swipeRowActionCommand = SwipeRowActionCommand(
                                row = ElementSelector(idRegex = "row"),
                                leftward = true,
                                distance = 150,
                            )
                        )
                    )
                )
            }
        }

        // Then
        driver.assertAnyEvent { it is Event.PerformGesture }
    }

    @Test
    fun `edgeSwipe drives a gesture through Orchestra`() {
        // Given
        val driver = driver {}

        // When
        Maestro(driver).use {
            runBlocking {
                orchestra(it).runFlow(
                    listOf(
                        MaestroCommand(
                            edgeSwipeCommand = EdgeSwipeCommand(
                                from = Edge.LEFT,
                            )
                        )
                    )
                )
            }
        }

        // Then
        driver.assertAnyEvent { it is Event.PerformGesture }
    }

    private fun orchestra(
        maestro: Maestro,
    ) = Orchestra(
        maestro,
        lookupTimeoutMs = 0L,
        optionalLookupTimeoutMs = 0L,
    )

    private fun driver(builder: FakeLayoutElement.() -> Unit): FakeDriver {
        val driver = FakeDriver()
        driver.setLayout(FakeLayoutElement().apply { builder() })
        driver.open()
        return driver
    }
}
