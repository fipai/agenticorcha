import { useState, useRef, useEffect } from 'react'
import { cn } from '../../utils/cn'

function CustomSelect({ options = [], value, onChange, placeholder = '请选择', className }) {
  const [open, setOpen] = useState(false)
  const ref = useRef(null)

  const selected = options.find((o) => o.value === value)

  useEffect(() => {
    function handleClickOutside(e) {
      if (ref.current && !ref.current.contains(e.target)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  return (
    <div className={cn('relative inline-block', className)} ref={ref}>
      <div
        className={cn(
          'flex items-center gap-2 border border-slate-200 rounded-md px-3 py-2 text-sm cursor-pointer select-none',
          'hover:border-primary-border transition-colors',
          open && 'border-primary'
        )}
        onClick={() => setOpen(!open)}
      >
        <span className={cn(!selected && 'text-slate-400')}>
          {selected ? selected.label : placeholder}
        </span>
        <i className={cn('fas fa-chevron-down text-slate-400 ml-auto transition-transform', open && 'rotate-180')} />
      </div>
      {open && (
        <div className={cn(
          'absolute top-full left-0 mt-1 bg-white border border-slate-200 rounded-lg shadow-lg z-50 min-w-40 py-1',
          'animate-in fade-in slide-in-from-top-2 duration-150'
        )}>
          {options.map((opt) => (
            <div
              key={opt.value}
              className={cn(
                'px-4 py-2 text-sm cursor-pointer transition-colors',
                opt.value === value ? 'bg-slate-100 text-primary font-medium' : 'hover:bg-slate-50'
              )}
              onClick={(e) => {
                e.stopPropagation()
                onChange(opt.value)
                setOpen(false)
              }}
            >
              {opt.label}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}

export default CustomSelect
