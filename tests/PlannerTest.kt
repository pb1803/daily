package com.daymind.privateapp

fun main() {
    var passed=0
    fun test(name:String, f:()->Unit) { f(); println("PASS $name"); passed++ }
    fun fixed(title:String,start:Int,duration:Int)=Task(title=title,start=start,duration=duration,fixed=true)
    fun flex(title:String,duration:Int,priority:Int=2,start:Int?=null)=Task(title=title,duration=duration,priority=priority,start=start)
    val p=Preferences(420,1380)
    test("fixed task retained") { val t=fixed("College",540,360); check(Planner.arrange(listOf(t),p).tasks.single()==t) }
    test("flexible task avoids fixed time") { val r=Planner.arrange(listOf(fixed("College",540,360),flex("Study",180)),p); check(r.tasks.first{it.title=="Study"}.start==900) }
    test("priority ordering") { val r=Planner.arrange(listOf(flex("Low",60,1),flex("High",60,3)),p); check(r.tasks.first().title=="High") }
    test("preferred time preserved") { check(Planner.arrange(listOf(flex("Gym",60,start=1000)),p).tasks.single().start==1000) }
    test("fixed conflicts reported") { check(Planner.arrange(listOf(fixed("A",540,60),fixed("B",570,60)),p).warnings.any{it.startsWith("Conflict")}) }
    test("back-to-back tasks do not overlap") { check(!Planner.overlap(fixed("A",540,60),fixed("B",600,60))) }
    test("unfit task is retained unscheduled") { val r=Planner.arrange(listOf(fixed("All day",420,960),flex("Study",60)),p); check(r.tasks.first{it.title=="Study"}.start==null && r.warnings.any{it.startsWith("No available")}) }
    test("completed task not moved") { val t=flex("Done",60,start=800).copy(done=true); check(Planner.arrange(listOf(t,flex("New",30)),p).tasks.first{it.done}==t) }
    test("out-of-window warning") { check(Planner.arrange(listOf(fixed("Early",360,30)),p).warnings.isNotEmpty()) }
    test("invalid duration rejected") { check(runCatching{Planner.arrange(listOf(flex("Bad",0)),p)}.isFailure) }
    test("invalid time rejected") { check(runCatching{Planner.parseTime("25:00")}.isFailure && Planner.parseTime("07:30")==450) }
    test("duplicate ID rejected") { val t=flex("A",60); check(runCatching{Planner.arrange(listOf(t,t),p)}.isFailure) }
    test("fixed without time rejected") { check(runCatching{Planner.validate(flex("A",30).copy(fixed=true))}.isFailure) }
    test("midnight overflow rejected") { check(runCatching{Planner.validate(fixed("A",1430,20))}.isFailure) }
    println("$passed tests passed")
}
