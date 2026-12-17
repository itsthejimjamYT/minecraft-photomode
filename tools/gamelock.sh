# Sourced by bgtest.sh and prodtest.sh: one test game at a time on this PC, whichever work copy starts it.
# The lock holds its owner's process number: only the owner takes it away, and one left by a killed run is cleared at
# once. (Before 2026-12-17 any run removed whatever lock stood there, so one slip made two games run from then on.)
LOCK=/e/Claude/Minecraft/_scratch/game.lock
lock_game() {
  local o
  until mkdir $LOCK 2>/dev/null; do
    o=$(cat $LOCK/owner 2>/dev/null)
    if [ -n "$o" ]; then
      kill -0 "$o" 2>/dev/null || { [ "$(cat $LOCK/owner 2>/dev/null)" = "$o" ] && mv $LOCK $LOCK.dead.$$ 2>/dev/null && rm -f $LOCK.dead.$$/owner && rmdir $LOCK.dead.$$; }
    elif [ -n "$(find $LOCK -maxdepth 0 -mmin +12 2>/dev/null)" ]; then rmdir $LOCK 2>/dev/null   # an older script's
    fi
    sleep $((3 + RANDOM % 4))
  done
  echo $$ > $LOCK/owner
}
unlock_game() { [ "$(cat $LOCK/owner 2>/dev/null)" = $$ ] && rm -f $LOCK/owner && rmdir $LOCK; }
