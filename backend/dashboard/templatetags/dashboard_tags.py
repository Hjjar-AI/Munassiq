from django import template
from dashboard.labels import choice, word

register=template.Library()


@register.simple_tag(takes_context=True)
def bi(context,arabic,english):
    return word(context.get('lang','ar'),arabic,english)


@register.simple_tag(takes_context=True)
def state(context,value):
    return choice(value,context.get('lang','ar'))


@register.filter
def words(value):
    return value.split()


@register.filter
def filled(values):
    """The links this person may use; `link()` returns None for the others."""
    return [value for value in values or [] if value]


@register.filter
def readable(value):
    if value is None or value=='':return '—'
    if isinstance(value,(list,tuple)):
        return ' · '.join(str(item) for item in value)
    return str(value)
