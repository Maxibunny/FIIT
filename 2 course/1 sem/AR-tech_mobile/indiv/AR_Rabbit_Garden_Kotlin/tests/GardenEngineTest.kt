import com.example.arrabbitgarden.core.*
import kotlin.math.abs

/** JVM-тест: не требует Android, физического телефона или сервисов Google. */
fun main() {
    // Любое касание клетки превращается в её стабильный центр.
    val corner = GardenGrid.cellAt(PlaneUv(-.29, -.29))!!
    check(corner.column == 0 && corner.row == 0)
    check(GardenGrid.cellAt(PlaneUv(1.30, 1.30))!!.title == "8:6")
    check(GardenGrid.cellAt(PlaneUv(1.31, .40)) == null)
    val original = PlaneQuad(listOf(PlanePixel(10.0, 20.0), PlanePixel(110.0,20.0),
        PlanePixel(110.0,120.0),PlanePixel(10.0,120.0)))
    val extended = PlaneUv(1.15, -.21)
    val reprojected = original.uvAtExtended(original.pixelAt(extended)!!)!!
    check(abs(reprojected.u-extended.u) < 1e-7 && abs(reprojected.v-extended.v) < 1e-7)
    check(original.uvAt(original.pixelAt(extended)!!) == null)

    // Кролик появляется, взрослеет и возвращается точно на начальный UV.
    val e = GardenEngine()
    val birth = e.addRabbit(corner.center, 1000)!!
    check(birth.growthPercent == 0)
    e.update(2300, 1.0)
    check(birth.stage == RabbitStage.RESTING)
    check(e.throwGrass(PlaneUv(.83,.70), 2400))
    check(!e.throwGrass(PlaneUv(.30,.45), 2500))
    check(e.grass?.assignedRabbitId == birth.id)
    var now=2400L
    repeat(800) { now += 40; e.update(now,.040) }
    check(e.grass == null)
    check(birth.stage == RabbitStage.RESTING)
    check(birth.location == birth.home)
    check(birth.feedings == 1 && birth.growthPercent > 0)

    // Добавляем второго: на кормление отправляется ТОЛЬКО ближайший кролик.
    val friend = e.addRabbit(PlaneUv(1.2,1.1), now)!!
    e.update(now+1300,1.0)
    check(e.rabbits.size == 2)
    val food = PlaneUv(1.15,1.15)
    check(e.throwGrass(food, now+1450))
    check(e.grass!!.assignedRabbitId == friend.id)
    val olderFeeds = birth.feedings
    repeat(350) { i -> e.update(now + 1450 + (i+1)*40L, .04) }
    check(friend.feedings == 1)
    check(birth.feedings == olderFeeds)
    check(friend.home == friend.location)
    check(e.events.any { it.kind == GardenEvent.Kind.GRASS })
    check(e.events.any { it.kind == GardenEvent.Kind.RETURNED })
    // Если корм положить сразу после рождения, кролик всё равно сначала вырастет.
    val rapid = GardenEngine()
    val baby = rapid.addRabbit(PlaneUv(.45,.45), 100L)!!
    check(rapid.throwGrass(PlaneUv(.55,.45), 150L))
    check(baby.stage == RabbitStage.APPEARING)
    rapid.update(1500L, .04)
    check(baby.stage == RabbitStage.TO_GRASS)
    repeat(250) { i -> rapid.update(1500L + (i+1)*40L, .04) }
    check(baby.feedings == 1 && baby.location == baby.home)
    // Удаление действующего кролика отменяет его кормление, сохраняя другого.
    val deleting = GardenEngine()
    val a = deleting.addRabbit(PlaneUv(.2, .2), 100)!!
    val b = deleting.addRabbit(PlaneUv(1.0, 1.0), 100)!!
    deleting.update(1500, .04)
    check(deleting.throwGrass(PlaneUv(.21, .21), 1550))
    check(deleting.grass?.assignedRabbitId == a.id)
    check(deleting.deleteRabbit(a.id))
    check(deleting.grass == null)
    check(deleting.rabbits.map { it.id } == listOf(b.id))
    check(!deleting.deleteRabbit(a.id))
    check(deleting.events.last().kind == GardenEvent.Kind.DELETE)
    // При восстановлении после удаления ВСЕХ номеров новые ID не повторяются.
    check(deleting.deleteRabbit(b.id))
    val lastId = deleting.lastIssuedRabbitId
    check(deleting.rabbits.isEmpty())
    val restored = GardenEngine()
    restored.restore(deleting.rabbits.toList(), deleting.events.toList(), lastId)
    val newcomer = restored.addRabbit(PlaneUv(.3, .4), 2000)!!
    check(newcomer.id > lastId && restored.events.any { it.kind == GardenEvent.Kind.DELETE })
    check(restored.rabbits.size == 1)
    println("PASS: сетка, гомография, движение, рост, ближайший, возврат, " +
        "удаление, отмена кормления, уникальный ID и история")
}
