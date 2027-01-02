package dev.hyperion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Runs a review in three steps when the question may not be asked under our own lock: take what is
 * to be checked while holding it, ask with no lock held, then take it again to act on the answers.
 * <p>
 * The start-up review asks the class tracker whether a target is in. That answer takes the target's
 * class loading lock, which a thread loading that class holds while its mixins run, and those report
 * back into the lock this review would hold. Taking the two in that order deadlocks the start.
 * <p>
 * The answers are as old as the question, so whoever acts on them has to judge each one again.
 */
final class Unlocked {
    private Unlocked(){}
    static <T> void review(Object monitor,Supplier<List<T>> gather,Predicate<T> ask,Consumer<List<T>> act){
        List<T> candidates;
        synchronized(monitor){candidates=gather.get();}
        if(candidates.isEmpty())return;
        var answered=new ArrayList<T>();
        for(var one:candidates)if(ask.test(one))answered.add(one);
        if(answered.isEmpty())return;
        synchronized(monitor){act.accept(answered);}
    }
}
