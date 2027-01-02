package dev.hyperion.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The start-up review asks the class tracker whether a target is in, and that answer takes the
 * target's class loading lock. A thread loading that class holds it while its mixins run, and those
 * report back into the review's own lock. These cases stand for that pair of threads.
 */
class UnlockedTest {
    /** Stands for the class loading lock of a target. */
    private static final Object CLASS_LOCK=new Object();
    /** Stands for Diagnostics.class, which the review and the injection report both take. */
    private static final Object OURS=new Object();

    /**
     * The review must not hold our lock while it asks, or the loading thread waiting for that lock
     * and this thread waiting for the class lock would each hold what the other needs.
     */
    @Test @Timeout(value=10,threadMode=ThreadMode.SEPARATE_THREAD) void theReviewAsksWithOurLockReleased() throws InterruptedException {
        // Without this the review could take the class lock first, and the order would be the other
        // way round however the production code behaves: the loading thread has to hold it by then.
        var ready=new CountDownLatch(1);
        var asking=new CountDownLatch(1);
        var reported=new CountDownLatch(1);
        var answers=new ArrayList<String>();
        // The loading thread: holds the class lock, then reports an injection into our lock.
        var loading=new Thread(()->{
            synchronized(CLASS_LOCK){
                ready.countDown();
                try{
                    if(!asking.await(8,TimeUnit.SECONDS))return;
                }catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                synchronized(OURS){answers.add("applied");}
            }
            reported.countDown();
        },"loading");
        loading.setDaemon(true);
        loading.start();
        assertTrue(ready.await(8,TimeUnit.SECONDS),"the loading thread must hold the class lock first");
        Unlocked.review(OURS,()->List.of("net.minecraft.client.gui.Gui"),target->{
            asking.countDown();
            // Whoever answers takes the class lock, as the real tracker does.
            synchronized(CLASS_LOCK){return true;}
        },found->answers.add("idle "+found.get(0)));
        assertTrue(reported.await(8,TimeUnit.SECONDS),"the loading thread must not be stuck on our lock");
        loading.join(2000);
        assertFalse(loading.isAlive());
        assertEquals(List.of("applied","idle net.minecraft.client.gui.Gui"),answers,
                     "the report got through first, and the review still ran");
    }

    /** The answer is as old as the question, so acting on it judges each one again under the lock. */
    @Test @Timeout(value=10,threadMode=ThreadMode.SEPARATE_THREAD) void whatTookPartDuringTheQueryIsNotCalledIdle() throws InterruptedException {
        var applied=new ArrayList<String>();
        var committed=new ArrayList<String>();
        var asking=new CountDownLatch(1);
        var done=new CountDownLatch(1);
        var injecting=new Thread(()->{
            try{
                if(!asking.await(8,TimeUnit.SECONDS))return;
            }catch(InterruptedException e){Thread.currentThread().interrupt();return;}
            // Arrives while the query is out: this target did take part after all.
            synchronized(OURS){applied.add("Gui");}
            done.countDown();
        },"injecting");
        injecting.setDaemon(true);
        injecting.start();
        Unlocked.review(OURS,()->List.of("Gui","Screen"),target->{
            asking.countDown();
            try{done.await(8,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
            return true;
        },found->{for(var one:found)if(!applied.contains(one))committed.add(one);});
        injecting.join(2000);
        assertEquals(List.of("Screen"),committed,"the one that took part meanwhile is not marked idle");
    }

    /** Nothing to ask about: the lock is taken once and the query never runs. */
    @Test void anEmptySnapshotAsksNothing(){
        var asked=new ArrayList<String>();
        Unlocked.review(OURS,List::<String>of,one->{asked.add(one);return true;},found->fail("nothing to act on"));
        assertEquals(List.of(),asked);
    }
}
