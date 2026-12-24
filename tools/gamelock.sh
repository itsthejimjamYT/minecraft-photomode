# Sourced by bgtest.sh and prodtest.sh: one test game at a time on this PC, whichever work copy starts it.
# The lock holds its owner's process number: only the owner takes it away, and one left by a killed run is cleared at
# once. Waiting runs go in the order they came (game.queue: one ticket each, named time.process). (Before 2026-12-17 any run removed whatever lock stood there, so one slip made two games run from then on.)
# PM_SLOT=2: a second game beside the first (James's OK for 2026-12-24): its own lock, and only with memory to spare.
SLOT=${PM_SLOT:+$PM_SLOT}; [ "$SLOT" = 1 ] && SLOT=
LOCK=/e/Claude/Minecraft/_scratch/game$SLOT.lock
QUEUE=/e/Claude/Minecraft/_scratch/game$SLOT.queue
first_in_line() {   # true when no living run came before ours
  local t
  for t in $(ls $QUEUE | sort -n); do
    [ "$t" = "$TICKET" ] && return 0
    kill -0 "${t##*.}" 2>/dev/null && return 1
    rm -f "$QUEUE/$t"
  done
  return 0
}
lock_game() {
  local o
  mkdir -p $QUEUE; TICKET=$(date +%s%N).$$; touch $QUEUE/$TICKET
  until first_in_line && mkdir $LOCK 2>/dev/null; do
    o=$(cat $LOCK/owner 2>/dev/null)
    if [ -n "$o" ]; then
      kill -0 "$o" 2>/dev/null || { [ "$(cat $LOCK/owner 2>/dev/null)" = "$o" ] && mv $LOCK $LOCK.dead.$$ 2>/dev/null && rm -f $LOCK.dead.$$/owner && rmdir $LOCK.dead.$$; }
    elif [ -n "$(find $LOCK -maxdepth 0 -mmin +12 2>/dev/null)" ]; then rmdir $LOCK 2>/dev/null   # an older script's
    fi
    sleep 2
  done
  echo $$ > $LOCK/owner; rm -f $QUEUE/$TICKET
  [ -z "$SLOT" ] || until [ "$(awk '/MemFree/{print int($2/1048576);exit}' /proc/meminfo)" -ge 11 ]; do sleep 5; done   # a game takes about 3 GB; 8 stay free
}
unlock_game() { [ "$(cat $LOCK/owner 2>/dev/null)" = $$ ] && rm -f $LOCK/owner && rmdir $LOCK; }
