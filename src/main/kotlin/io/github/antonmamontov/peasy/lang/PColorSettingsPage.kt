package io.github.antonmamontov.peasy.lang

import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import javax.swing.Icon

class PColorSettingsPage : ColorSettingsPage {
    override fun getDisplayName(): String = "P"

    override fun getIcon(): Icon = PIcons.FILE

    override fun getHighlighter(): SyntaxHighlighter = PSyntaxHighlighter()

    override fun getAttributeDescriptors(): Array<AttributesDescriptor> = DESCRIPTORS

    override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY

    override fun getAdditionalHighlightingTagToDescriptorMap(): Map<String, TextAttributesKey> = TAGS

    override fun getDemoText(): String = """
        /* A client that withdraws from a bank server */
        event <event>eWithDrawReq</event>: tWithDrawReq;
        type <type>tWithDrawReq</type> = (source: Client, accountId: int, amount: int, rId: int);

        machine <machine>Client</machine>
        {
          var server: BankServer;
          var accountId: int;

          start state <state>Init</state> {
            entry (input: (serv: BankServer, accountId: int)) {
              server = input.serv;
              accountId = input.accountId;
              goto <state>WithdrawMoney</state>;
            }
          }

          state <state>WithdrawMoney</state> {
            entry {
              // tries to withdraw a random amount
              send server, eWithDrawReq, (source = this, accountId = accountId, amount = <call>WithdrawAmount</call>(), rId = 1);
            }
          }

          fun <fun>WithdrawAmount</fun>(): int {
            return choose(10) * 10 + 0.5;
          }
        }

        test <fun>tcSingleClient</fun> [main=TestWithSingleClient]:
          assert BankBalanceIsAlwaysCorrect in (union Client, Bank, { TestWithSingleClient });

        print format("balance is {0}", 100) @
    """.trimIndent()

    private companion object {
        val DESCRIPTORS = arrayOf(
            AttributesDescriptor("Keyword", PColors.KEYWORD),
            AttributesDescriptor("Primitive type", PColors.PRIMITIVE_TYPE),
            AttributesDescriptor("Identifier", PColors.IDENTIFIER),
            AttributesDescriptor("Number", PColors.NUMBER),
            AttributesDescriptor("String", PColors.STRING),
            AttributesDescriptor("Comments//Line comment", PColors.LINE_COMMENT),
            AttributesDescriptor("Comments//Block comment", PColors.BLOCK_COMMENT),
            AttributesDescriptor("Braces and Operators//Braces", PColors.BRACES),
            AttributesDescriptor("Braces and Operators//Parentheses", PColors.PARENTHESES),
            AttributesDescriptor("Braces and Operators//Brackets", PColors.BRACKETS),
            AttributesDescriptor("Braces and Operators//Semicolon", PColors.SEMICOLON),
            AttributesDescriptor("Braces and Operators//Comma", PColors.COMMA),
            AttributesDescriptor("Braces and Operators//Dot", PColors.DOT),
            AttributesDescriptor("Braces and Operators//Operator", PColors.OPERATOR),
            AttributesDescriptor("Bad character", PColors.BAD_CHARACTER),
            AttributesDescriptor("Declarations//Machine, spec or interface", PColors.MACHINE_NAME),
            AttributesDescriptor("Declarations//Type or enum", PColors.TYPE_NAME),
            AttributesDescriptor("Declarations//Function or test", PColors.FUNCTION_DECLARATION),
            AttributesDescriptor("Declarations//State", PColors.STATE_NAME),
            AttributesDescriptor("Declarations//Event", PColors.EVENT_NAME),
            AttributesDescriptor("Function call", PColors.FUNCTION_CALL),
        )

        val TAGS = mapOf(
            "machine" to PColors.MACHINE_NAME,
            "type" to PColors.TYPE_NAME,
            "fun" to PColors.FUNCTION_DECLARATION,
            "call" to PColors.FUNCTION_CALL,
            "state" to PColors.STATE_NAME,
            "event" to PColors.EVENT_NAME,
        )
    }
}
