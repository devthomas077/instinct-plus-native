#!/usr/bin/env python3
"""Break: a send is dropped instead of queued, so a message written offline never appears and never
goes out when the network returns. The network walk asserts both, so it has to go red."""
import sys
p = 'app/src/main/java/com/thomas0maged/relay/ChatViewModel.kt'
s = open(p, encoding='utf-8').read()
old = '''    fun send() {
        val text = _draft.value
        if (text.isBlank()) return
        lastSent = text
        _draft.value = ""'''
new = '''    fun send() {
        val text = _draft.value
        if (text.isBlank()) return
        lastSent = text
        _draft.value = ""
        if (true) return'''
if s.count(old) != 1:
    print('PROBE ANCHOR MISSING: send() changed')
    sys.exit(2)
open(p, 'w', encoding='utf-8').write(s.replace(old, new))
print('PROBE APPLIED: a send is dropped instead of queued')
