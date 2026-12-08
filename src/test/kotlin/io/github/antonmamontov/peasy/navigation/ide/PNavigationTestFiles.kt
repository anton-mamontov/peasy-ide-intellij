package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement

val CONTRACTS = """
    |enum Phase { Waiting, Done }
    |type Key = (ownerId: int, accountId: int);
    |event Saved: Key;
    |""".trimMargin()

val MACHINES = """
    |machine Left {
    |  var phase: Phase;
    |  start state Waiting {
    |    entry (input: Key) {
    |      var key: Key;
    |      key = input;
    |      phase = Waiting;
    |      helper();
    |      goto Done;
    |    }
    |  }
    |  state Done { }
    |  fun helper() { var count: int; count = 1; }
    |}
    |
    |machine Right {
    |  start state Init {
    |    entry { helper(); }
    |  }
    |  fun helper() { var count: int; count = 2; }
    |}
    |""".trimMargin()

fun where(element: PsiElement): String {
    val document = PsiDocumentManager.getInstance(element.project).getDocument(element.containingFile)!!
    return "${element.containingFile.name}:${document.getLineNumber(element.textRange.startOffset) + 1}"
}
